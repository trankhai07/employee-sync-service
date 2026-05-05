package com.vht.iva.sync.config;

import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.Employee;
import com.vht.iva.sync.model.Group;
import com.vht.iva.sync.model.GroupDeviceIVA;
import com.vht.iva.sync.service.AuthService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.*;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Slf4j
@Configuration
@Profile("dev")
public class DevConfig {

    @Bean
    public RestTemplate restTemplate() {
        RestTemplate rt = new RestTemplate();
        rt.getInterceptors().add(new CameraStubInterceptor());
        return rt;
    }

    @Bean
    public ApplicationRunner seedData(MongoTemplate mongo, AuthService authService) {
        return args -> {
            // Dev user: admin / admin123
            if (mongo.getCollection("User").countDocuments() == 0) {
                authService.createUser("admin", "admin123");
                log.info("[DEV] Seeded user: admin / admin123");
            }
            // save() upserts by _id — safe to call repeatedly without needing auth for drop
            DeviceIVA device = new DeviceIVA();
            device.setId("device-001");
            device.setGroupId("group-001");
            device.setCamUsername("admin");
            device.setCamPassword("7c1488b6367a399d05b6fb00a6b5751d");
            device.setIpDevice("192.168.1.17");
            mongo.save(device);

            GroupDeviceIVA group = new GroupDeviceIVA();
            group.setId("device-001");
            group.setDeviceId("device-001");
            group.setGroupId("group-001");
            group.setCamAppAddr("192.168.1.17");
            // mqttServer = false → dùng HTTP handler
            mongo.save(group);

            // IDs phải là 24-char hex (ObjectId format) vì EmployeePageReader dùng new ObjectId(lastId)
            mongo.save(emp("656d70000000000000000001", "EMP001", "nguyen.van.a",  "Nguyễn Văn A", "group-001", "DEPT001", "1990"));
            mongo.save(emp("656d70000000000000000002", "EMP002", "tran.thi.b",    "Trần Thị B",   "group-001", "DEPT001", "1995"));
            mongo.save(emp("656d70000000000000000003", "EMP003", "le.van.c",      "Lê Văn C",     "group-001", "DEPT002", "1988"));

            // ── Groups (tree: group-001 → group-002) ─────────────────────────
            Group rootGroup = new Group();
            rootGroup.setId("group-001");
            rootGroup.setName("Group Root");
            rootGroup.setAncestorIds(List.of());
            mongo.save(rootGroup);

            Group childGroup = new Group();
            childGroup.setId("group-002");
            childGroup.setName("Group Con");
            childGroup.setAncestorIds(List.of("group-001"));
            mongo.save(childGroup);

            // ── Device + GroupDeviceIVA cho group-002 ────────────────────────
            DeviceIVA device2 = new DeviceIVA();
            device2.setId("device-002");
            device2.setGroupId("group-002");
            device2.setCamUsername("admin");
            device2.setCamPassword("7c1488b6367a399d05b6fb00a6b5751d");
            device2.setIpDevice("192.168.1.18");
            mongo.save(device2);

            GroupDeviceIVA group2 = new GroupDeviceIVA();
            group2.setId("device-002");
            group2.setDeviceId("device-002");
            group2.setGroupId("group-002");
            group2.setCamAppAddr("192.168.1.18");
            mongo.save(group2);

            // Employee thuộc group-002
            mongo.save(emp("656d70000000000000000004", "EMP004", "pham.van.d",
                    "Phạm Văn D", "group-002", "DEPT001", "1992"));

            log.info("[DEV] Seeded: group-001 (root) → group-002 (child), 2 devices, 4 employees");
        };
    }

    private Employee emp(String id, String maNV, String username, String fullName,
                         String groupId, String deptId, String yob) {
        Employee e = new Employee();
        e.setId(id);
        e.setMaNV(maNV);
        e.setUsername(username);
        e.setFullName(fullName);
        e.setGroupId(groupId);
        e.setDepartmentId(deptId);
        e.setYearOfBirth(yob);
        return e;
    }

    // ── Camera stub ──────────────────────────────────────────────────────────

    static class CameraStubInterceptor implements ClientHttpRequestInterceptor {

        @Override
        public ClientHttpResponse intercept(org.springframework.http.HttpRequest request,
                                            byte[] body,
                                            ClientHttpRequestExecution execution) {
            String path = request.getURI().getPath();
            if (path.contains("jvsweb.cgi")) {
                String bodyStr = new String(body, StandardCharsets.UTF_8);
                if (bodyStr.contains("login_in")) {
                    log.debug("[STUB] Token request → returning dev token");
                    return json("{\"uri\":\"/system/account/login_in\",\"result\":{\"access_token\":\"dev-stub-token\"},\"code\":0}");
                } else if (bodyStr.contains("person/list")) {
                    log.debug("[STUB] person/list → returning dev employees");
                    return json("{\"uri\":\"/person/list\",\"result\":{\"total\":4,\"list\":[" +
                            "{\"pid\":\"nguyen.van.a\"},{\"pid\":\"tran.thi.b\"},{\"pid\":\"le.van.c\"},{\"pid\":\"pham.van.d\"}]},\"code\":0}");
                } else if (bodyStr.contains("/person/delete")) {
                    log.debug("[STUB] personDelete request → returning success");
                    return json("{\"uri\":\"/person/delete\",\"result\":{},\"code\":0}");
                } else {
                    log.debug("[STUB] personAdd request → returning success");
                    return json("{\"uri\":\"/person/add\",\"result\":{\"pid\":\"stub-ok\"},\"code\":0}");
                }
            }
            // avatar URL → trả về dummy JPEG bytes
            log.debug("[STUB] Photo request {} → returning dummy bytes", request.getURI());
            return binary(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9});
        }

        private ClientHttpResponse json(String body) {
            return stub(body.getBytes(StandardCharsets.UTF_8), MediaType.APPLICATION_JSON);
        }

        private ClientHttpResponse binary(byte[] bytes) {
            return stub(bytes, MediaType.IMAGE_JPEG);
        }

        private ClientHttpResponse stub(byte[] bytes, MediaType contentType) {
            return new ClientHttpResponse() {
                @Override public HttpStatusCode getStatusCode() { return HttpStatus.OK; }
                @Override public String getStatusText() { return "OK"; }
                @Override public void close() {}
                @Override public InputStream getBody() { return new ByteArrayInputStream(bytes); }
                @Override public HttpHeaders getHeaders() {
                    HttpHeaders h = new HttpHeaders();
                    h.setContentType(contentType);
                    h.setContentLength(bytes.length);
                    return h;
                }
            };
        }
    }
}
