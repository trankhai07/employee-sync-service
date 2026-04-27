package com.vht.iva.sync.service.handler;

import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.Employee;
import com.vht.iva.sync.model.GroupDeviceIVA;
import com.vht.iva.sync.service.ResultApplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.*;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class MqttDeviceHandler implements DeviceHandler {

    private final ResultApplier resultApplier;

    @Value("${mqtt.broker.url}")
    private String brokerUrl;

    @Value("${mqtt.response.timeout-ms:10000}")
    private long responseTimeoutMs;

    private static final String SUCCESS_KEYWORD = "Faces added successfully";
    private static final int QOS = 1;

    @Override
    public boolean handle(DeviceIVA device, GroupDeviceIVA group, List<Employee> batch,
                          Map<String, String> usernameToEmployeeId, String jobId) {
        try {
            String publishTopic  = buildPublishTopic(device);  // TODO: confirm topic format
            String responseTopic = publishTopic + "/response"; // TODO: confirm response topic

            JSONObject payload = buildPayload(device, batch);

            JSONObject[] responseHolder = new JSONObject[1];
            Object lock = new Object();

            MqttClient client = new MqttClient(brokerUrl, MqttClient.generateClientId());
            MqttConnectOptions opts = new MqttConnectOptions();
            opts.setCleanSession(true);
            opts.setConnectionTimeout((int) (responseTimeoutMs / 1000));
            client.connect(opts);

            client.subscribe(responseTopic, QOS, (topic, msg) -> {
                responseHolder[0] = new JSONObject(new String(msg.getPayload()));
                synchronized (lock) {
                    lock.notifyAll();
                }
            });

            client.publish(publishTopic, payload.toString().getBytes(), QOS, false);

            synchronized (lock) {
                lock.wait(responseTimeoutMs);
            }
            client.disconnect();

            if (responseHolder[0] == null) {
                log.warn("[job={}] MQTT timeout for device {}", jobId, device.getId());
                return false;
            }

            String message = responseHolder[0].optString("message", "");
            if (message.contains(SUCCESS_KEYWORD)) {
                JSONObject nestedData = responseHolder[0].optJSONObject("data");
                if (nestedData != null) {
                    resultApplier.apply(nestedData, device.getId(), "message", usernameToEmployeeId);
                }
                return true;
            }

            log.warn("[job={}] MQTT device {} non-success message: {}", jobId, device.getId(), message);
            resultApplier.markAllFailed(device.getId(), usernameToEmployeeId);
            return false;

        } catch (Exception e) {
            log.error("[job={}] MQTT error for device {}: {}", jobId, device.getId(), e.getMessage());
            return false;
        }
    }

    private JSONObject buildPayload(DeviceIVA device, List<Employee> batch) {
        // TODO: implement CloudAI2AddFaceForm equivalent payload structure
        JSONObject payload = new JSONObject();
        payload.put("cameraId", device.getId());
        payload.put("username", device.getCamUsername());
        payload.put("password", device.getCamPassword());
        // TODO: add employee face data array
        return payload;
    }

    private String buildPublishTopic(DeviceIVA device) {
        // TODO: confirm MQTT topic format with team
        return "device/" + device.getId() + "/face/add";
    }
}
