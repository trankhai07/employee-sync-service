//package com.vht.iva.sync.service.handler;
//
//import com.vht.iva.sync.model.DeviceIVA;
//import com.vht.iva.sync.model.Employee;
//import com.vht.iva.sync.model.GroupDeviceIVA;
//import com.vht.iva.sync.service.ResultApplier;
//import org.junit.jupiter.api.BeforeEach;
//import org.junit.jupiter.api.Test;
//import org.junit.jupiter.api.extension.ExtendWith;
//import org.mockito.Mock;
//import org.mockito.junit.jupiter.MockitoExtension;
//import org.springframework.core.io.ByteArrayResource;
//import org.springframework.http.HttpMethod;
//import org.springframework.http.HttpStatus;
//import org.springframework.http.MediaType;
//import org.springframework.test.web.client.MockRestServiceServer;
//import org.springframework.web.client.RestTemplate;
//
//import java.util.Base64;
//import java.util.List;
//import java.util.Map;
//
//import static org.assertj.core.api.Assertions.assertThat;
//import static org.assertj.core.api.Assertions.assertThatThrownBy;
//import static org.mockito.Mockito.verify;
//import static org.mockito.Mockito.verifyNoInteractions;
//import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
//import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
//
//@ExtendWith(MockitoExtension.class)
//class HttpDeviceHandlerTest {
//
//    @Mock
//    private ResultApplier resultApplier;
//
//    private RestTemplate restTemplate;
//    private MockRestServiceServer server;
//    private HttpDeviceHandler handler;
//
//    private static final String CAM_ADDR = "10.0.0.1";
//    private static final String BASE_URL = "http://" + CAM_ADDR;
//    private static final String CGI_URL = BASE_URL + HttpDeviceHandler.CGI_ENDPOINT;
//    private static final String TOKEN = "1777447138";
//    private static final String PHOTO_URL = "http://photo-server/photo.jpg";
//
//    // Wrapped response helpers
//    private static String tokenResponse(String token) {
//        return "{\"uri\":\"/system/account/login_in\",\"result\":{\"access_token\":\"" + token + "\"},\"code\":0}";
//    }
//
//    private static String personAddResponse(String pid) {
//        return "{\"uri\":\"/person/add\",\"result\":{\"pid\":\"" + pid + "\"},\"code\":0}";
//    }
//
//    @BeforeEach
//    void setUp() {
//        restTemplate = new RestTemplate();
//        server = MockRestServiceServer.createServer(restTemplate);
//        handler = new HttpDeviceHandler(restTemplate, resultApplier);
//    }
//
//    // ── handle() ──────────────────────────────────────────────────────────────
//
//    @Test
//    void handle_success_singleEmployee() {
//        expectToken();
//        expectPhoto(PHOTO_URL, new byte[]{1, 2, 3});
//        expectPersonAdd("emp1", true);
//
//        boolean result = handler.handle(
//                makeDevice("dev1"), makeGroup(), List.of(makeEmployee("emp1", "id1", PHOTO_URL)),
//                Map.of("emp1", "id1"), "job1");
//
//        assertThat(result).isTrue();
//        verify(resultApplier).markOne("dev1", "id1", true);
//        server.verify();
//    }
//
//    @Test
//    void handle_success_multipleEmployees() {
//        expectToken();
//        expectPhoto("http://server/p1.jpg", new byte[]{10});
//        expectPersonAdd("emp1", true);
//        expectPhoto("http://server/p2.jpg", new byte[]{20});
//        expectPersonAdd("emp2", true);
//
//        Employee emp1 = makeEmployee("emp1", "id1", "http://server/p1.jpg");
//        Employee emp2 = makeEmployee("emp2", "id2", "http://server/p2.jpg");
//
//        boolean result = handler.handle(
//                makeDevice("dev1"), makeGroup(), List.of(emp1, emp2),
//                Map.of("emp1", "id1", "emp2", "id2"), "job1");
//


//        assertThat(result).isTrue();
//        verify(resultApplier).markOne("dev1", "id1", true);
//        verify(resultApplier).markOne("dev1", "id2", true);
//        server.verify();
//    }
//
//    @Test
//    void handle_tokenFails_throwsException() {
//        server.expect(requestTo(CGI_URL))
//              .andExpect(method(HttpMethod.GET))
//              .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
//
//        assertThatThrownBy(() ->
//                handler.handle(makeDevice("dev1"), makeGroup(), List.of(makeEmployee("emp1", "id1", PHOTO_URL)),
//                        Map.of("emp1", "id1"), "job1"))
//                .isInstanceOf(RuntimeException.class);
//
//        verifyNoInteractions(resultApplier);
//        server.verify();
//    }
//
//    @Test
//    void handle_personAddReturnedNoPid_marksEmployeeFailed() {
//        expectToken();
//        expectPhoto(PHOTO_URL, new byte[]{1});
//        // result object present but no pid field → fail
//        server.expect(requestTo(CGI_URL))
//              .andExpect(method(HttpMethod.POST))
//              .andRespond(withSuccess("{\"uri\":\"/person/add\",\"result\":{},\"code\":0}", MediaType.APPLICATION_JSON));
//
//        boolean result = handler.handle(
//                makeDevice("dev1"), makeGroup(), List.of(makeEmployee("emp1", "id1", PHOTO_URL)),
//                Map.of("emp1", "id1"), "job1");
//
//        assertThat(result).isTrue();
//        verify(resultApplier).markOne("dev1", "id1", false);
//        server.verify();
//    }
//
//    @Test
//    void handle_photoFetchFails_addPersonWithEmptyPhoto_thenAppliesResult() {
//        expectToken();
//        server.expect(requestTo(PHOTO_URL))
//              .andRespond(withStatus(HttpStatus.NOT_FOUND));
//        expectPersonAdd("emp1", true);
//
//        boolean result = handler.handle(
//                makeDevice("dev1"), makeGroup(), List.of(makeEmployee("emp1", "id1", PHOTO_URL)),
//                Map.of("emp1", "id1"), "job1");
//
//        assertThat(result).isTrue();
//        verify(resultApplier).markOne("dev1", "id1", true);
//        server.verify();
//    }
//
//    @Test
//    void handle_personAddNon2xx_marksEmployeeFailed() {
//        expectToken();
//        expectPhoto(PHOTO_URL, new byte[]{5});
//        server.expect(requestTo(CGI_URL))
//              .andExpect(method(HttpMethod.POST))
//              .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
//
//        boolean result = handler.handle(
//                makeDevice("dev1"), makeGroup(), List.of(makeEmployee("emp1", "id1", PHOTO_URL)),
//                Map.of("emp1", "id1"), "job1");
//
//        assertThat(result).isTrue();
//        verify(resultApplier).markOne("dev1", "id1", false);
//        server.verify();
//    }
//
//    // ── fetchToken() ──────────────────────────────────────────────────────────
//
//    @Test
//    void fetchToken_success_returnsToken() {
//        server.expect(requestTo(CGI_URL))
//              .andExpect(method(HttpMethod.GET))
//              .andExpect(content().contentType(MediaType.APPLICATION_JSON))
//              .andRespond(withSuccess(tokenResponse(TOKEN), MediaType.APPLICATION_JSON));
//
//        String token = handler.fetchToken(BASE_URL, "admin", "pass", "job1", "dev1");
//
//        assertThat(token).isEqualTo(TOKEN);
//        server.verify();
//    }
//
//    @Test
//    void fetchToken_non2xxStatus_throwsException() {
//        server.expect(requestTo(CGI_URL))
//              .andExpect(method(HttpMethod.GET))
//              .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
//
//        assertThatThrownBy(() -> handler.fetchToken(BASE_URL, "user", "wrong", "job1", "dev1"))
//                .isInstanceOf(RuntimeException.class)
//                .hasMessageContaining("Token request failed");
//    }
//
//    @Test
//    void fetchToken_emptyAccessToken_throwsException() {
//        server.expect(requestTo(CGI_URL))
//              .andExpect(method(HttpMethod.GET))
//              .andRespond(withSuccess("{\"result\":{},\"code\":0}", MediaType.APPLICATION_JSON));
//
//        assertThatThrownBy(() -> handler.fetchToken(BASE_URL, "user", "pass", "job1", "dev1"))
//                .isInstanceOf(RuntimeException.class)
//                .hasMessageContaining("Empty access_token");
//    }
//
//    @Test
//    void fetchToken_missingResultObject_throwsException() {
//        server.expect(requestTo(CGI_URL))
//              .andExpect(method(HttpMethod.GET))
//              .andRespond(withSuccess("{\"code\":0}", MediaType.APPLICATION_JSON));
//
//        assertThatThrownBy(() -> handler.fetchToken(BASE_URL, "user", "pass", "job1", "dev1"))
//                .isInstanceOf(RuntimeException.class)
//                .hasMessageContaining("Empty access_token");
//    }
//
//    // ── fetchBase64Photo() ────────────────────────────────────────────────────
//
//    @Test
//    void fetchBase64Photo_nullUrl_returnsEmpty() {
//        assertThat(handler.fetchBase64Photo(null)).isEmpty();
//    }
//
//    @Test
//    void fetchBase64Photo_blankUrl_returnsEmpty() {
//        assertThat(handler.fetchBase64Photo("   ")).isEmpty();
//    }
//
//    @Test
//    void fetchBase64Photo_validUrl_returnsBase64EncodedBytes() {
//        byte[] imageBytes = {65, 66, 67};
//        server.expect(requestTo(PHOTO_URL))
//              .andRespond(withSuccess(new ByteArrayResource(imageBytes), MediaType.IMAGE_JPEG));
//
//        String result = handler.fetchBase64Photo(PHOTO_URL);
//
//        assertThat(result).isEqualTo(Base64.getEncoder().encodeToString(imageBytes));
//        server.verify();
//    }
//
//    @Test
//    void fetchBase64Photo_fetchError_returnsEmpty() {
//        server.expect(requestTo(PHOTO_URL))
//              .andRespond(withStatus(HttpStatus.NOT_FOUND));
//
//        assertThat(handler.fetchBase64Photo(PHOTO_URL)).isEmpty();
//        server.verify();
//    }
//
//    // ── parseAge() ────────────────────────────────────────────────────────────
//
//    @Test
//    void parseAge_validYear_returnsCorrectAge() {
//        assertThat(handler.parseAge("1990", 2026)).isEqualTo(36);
//    }
//
//    @Test
//    void parseAge_nullYear_returnsZero() {
//        assertThat(handler.parseAge(null, 2026)).isZero();
//    }
//
//    @Test
//    void parseAge_blankYear_returnsZero() {
//        assertThat(handler.parseAge("", 2026)).isZero();
//    }
//
//    @Test
//    void parseAge_nonNumericYear_returnsZero() {
//        assertThat(handler.parseAge("N/A", 2026)).isZero();
//    }
//
//    @Test
//    void parseAge_zeroYear_returnsZero() {
//        assertThat(handler.parseAge("0", 2026)).isZero();
//    }
//
//
//    // ── helpers ───────────────────────────────────────────────────────────────
//
//    private void expectToken() {
//        server.expect(requestTo(CGI_URL))
//              .andExpect(method(HttpMethod.GET))
//              .andRespond(withSuccess(tokenResponse(TOKEN), MediaType.APPLICATION_JSON));
//    }
//
//    private void expectPhoto(String url, byte[] bytes) {
//        server.expect(requestTo(url))
//              .andExpect(method(HttpMethod.GET))
//              .andRespond(withSuccess(new ByteArrayResource(bytes), MediaType.IMAGE_JPEG));
//    }
//
//    private void expectPersonAdd(String pid, boolean success) {
//        String body = success ? personAddResponse(pid) : "{\"result\":{},\"code\":1}";
//        server.expect(requestTo(CGI_URL))
//              .andExpect(method(HttpMethod.POST))
//              .andExpect(header("access_token", TOKEN))
//              .andExpect(content().contentType(MediaType.APPLICATION_JSON))
//              .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
//    }
//
//    private Employee makeEmployee(String username, String id, String avatarFile) {
//        Employee e = new Employee();
//        e.setId(id);
//        e.setUsername(username);
//        e.setYearOfBirth("1990");
//        e.setDepartmentId("dept1");
//        e.setAvatarFile(avatarFile);
//        return e;
//    }
//
//    private DeviceIVA makeDevice(String id) {
//        DeviceIVA d = new DeviceIVA();
//        d.setId(id);
//        d.setCamUsername("admin");
//        d.setCamPassword("pass");
//        return d;
//    }
//
//    private GroupDeviceIVA makeGroup() {
//        GroupDeviceIVA g = new GroupDeviceIVA();
//        g.setCamAppAddr(CAM_ADDR);
//        return g;
//    }
//}
