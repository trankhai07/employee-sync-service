//package com.vht.iva.sync.service;
//
//import com.vht.iva.sync.model.DeviceIVA;
//import com.vht.iva.sync.model.Employee;
//import com.vht.iva.sync.model.GroupDeviceIVA;
//import com.vht.iva.sync.repository.GroupDeviceIVARepository;
//import com.vht.iva.sync.service.handler.HttpDeviceHandler;
//import com.vht.iva.sync.service.handler.MqttDeviceHandler;
//import org.junit.jupiter.api.BeforeEach;
//import org.junit.jupiter.api.Test;
//import org.junit.jupiter.api.extension.ExtendWith;
//import org.mockito.InjectMocks;
//import org.mockito.Mock;
//import org.mockito.junit.jupiter.MockitoExtension;
//import org.springframework.test.util.ReflectionTestUtils;
//
//import java.util.List;
//import java.util.Map;
//import java.util.Optional;
//
//import static org.assertj.core.api.Assertions.assertThat;
//import static org.mockito.ArgumentMatchers.any;
//import static org.mockito.ArgumentMatchers.anyMap;
//import static org.mockito.ArgumentMatchers.eq;
//import static org.mockito.ArgumentMatchers.isNull;
//import static org.mockito.Mockito.*;
//
//@ExtendWith(MockitoExtension.class)
//class DeviceSyncWorkerTest {
//
//    @Mock private GroupDeviceIVARepository groupDeviceIVARepository;
//    @Mock private EmployeePageReader pageReader;
//    @Mock private HttpDeviceHandler httpDeviceHandler;
//    @Mock private MqttDeviceHandler mqttDeviceHandler;
//    @Mock private ResultApplier resultApplier;
//
//    @InjectMocks
//    private DeviceSyncWorker worker;
//
//    private static final String JOB_ID = "job1";
//    private static final String GROUP_ID = "g1";
//    private static final String DEPT_ID = "d1";
//
//    @BeforeEach
//    void setUp() {
//        // Avoid 30-second sleep from 5-retry exponential backoff in failure tests
//        ReflectionTestUtils.setField(worker, "initialBackoffMs", 1L);
//    }
//
//    // ── group not found ───────────────────────────────────────────────────────
//
//    @Test
//    void process_groupNotFound_returnsZeroWithoutCallingHandler() {
//        when(groupDeviceIVARepository.findById("dev1")).thenReturn(Optional.empty());
//
//        DeviceSyncWorker.WorkerResult result = worker.process(makeDevice("dev1"), GROUP_ID, DEPT_ID, JOB_ID);
//
//        assertThat(result.success()).isZero();
//        assertThat(result.failed()).isZero();
//        verifyNoInteractions(httpDeviceHandler, mqttDeviceHandler, pageReader);
//    }
//
//    // ── protocol selection ────────────────────────────────────────────────────
//
//    @Test
//    void process_nonMqttGroup_usesHttpHandler() {
//        GroupDeviceIVA group = makeGroup(false);
//        when(groupDeviceIVARepository.findById("dev1")).thenReturn(Optional.of(group));
//        when(pageReader.nextPage(eq(GROUP_ID), eq(DEPT_ID), isNull()))
//                .thenReturn(List.of(makeEmployee("emp1")));
//        when(pageReader.nextPage(eq(GROUP_ID), eq(DEPT_ID), eq("emp1")))
//                .thenReturn(List.of());
//        when(httpDeviceHandler.handle(any(), any(), any(), any(), any())).thenReturn(true);
//
//        worker.process(makeDevice("dev1"), GROUP_ID, DEPT_ID, JOB_ID);
//
//        verify(httpDeviceHandler).handle(any(), any(), any(), any(), eq(JOB_ID));
//        verifyNoInteractions(mqttDeviceHandler);
//    }
//
//    @Test
//    void process_mqttGroup_usesMqttHandler() {
//        GroupDeviceIVA group = makeGroup(true);
//        when(groupDeviceIVARepository.findById("dev1")).thenReturn(Optional.of(group));
//        when(pageReader.nextPage(eq(GROUP_ID), eq(DEPT_ID), isNull()))
//                .thenReturn(List.of(makeEmployee("emp1")));
//        when(pageReader.nextPage(eq(GROUP_ID), eq(DEPT_ID), eq("emp1")))
//                .thenReturn(List.of());
//        when(mqttDeviceHandler.handle(any(), any(), any(), any(), any())).thenReturn(true);
//
//        worker.process(makeDevice("dev1"), GROUP_ID, DEPT_ID, JOB_ID);
//
//        verify(mqttDeviceHandler).handle(any(), any(), any(), any(), eq(JOB_ID));
//        verifyNoInteractions(httpDeviceHandler);
//    }
//
//    // ── pagination ────────────────────────────────────────────────────────────
//
//    @Test
//    void process_emptyFirstPage_returnsZero() {
//        when(groupDeviceIVARepository.findById("dev1")).thenReturn(Optional.of(makeGroup(false)));
//        when(pageReader.nextPage(GROUP_ID, DEPT_ID, null)).thenReturn(List.of());
//
//        DeviceSyncWorker.WorkerResult result = worker.process(makeDevice("dev1"), GROUP_ID, DEPT_ID, JOB_ID);
//
//        assertThat(result.success()).isZero();
//        assertThat(result.failed()).isZero();
//        verifyNoInteractions(httpDeviceHandler);
//    }
//
//    @Test
//    void process_twoPages_processesAllEmployees() {
//        Employee emp1 = makeEmployee("e1");
//        Employee emp2 = makeEmployee("e2");
//
//        when(groupDeviceIVARepository.findById("dev1")).thenReturn(Optional.of(makeGroup(false)));
//        when(pageReader.nextPage(GROUP_ID, DEPT_ID, null)).thenReturn(List.of(emp1));
//        when(pageReader.nextPage(GROUP_ID, DEPT_ID, "e1")).thenReturn(List.of(emp2));
//        when(pageReader.nextPage(GROUP_ID, DEPT_ID, "e2")).thenReturn(List.of());
//        when(httpDeviceHandler.handle(any(), any(), any(), any(), any())).thenReturn(true);
//
//        DeviceSyncWorker.WorkerResult result = worker.process(makeDevice("dev1"), GROUP_ID, DEPT_ID, JOB_ID);
//
//        assertThat(result.success()).isEqualTo(2);
//        assertThat(result.failed()).isZero();
//        verify(httpDeviceHandler, times(2)).handle(any(), any(), any(), any(), any());
//    }
//
//    // ── success / failure accounting ──────────────────────────────────────────
//
//    @Test
//    void process_handlerSucceeds_countsEmployeesAsSuccess() {
//        Employee emp = makeEmployee("emp1");
//
//        when(groupDeviceIVARepository.findById("dev1")).thenReturn(Optional.of(makeGroup(false)));
//        when(pageReader.nextPage(GROUP_ID, DEPT_ID, null)).thenReturn(List.of(emp));
//        when(pageReader.nextPage(GROUP_ID, DEPT_ID, "emp1")).thenReturn(List.of());
//        when(httpDeviceHandler.handle(any(), any(), any(), any(), any())).thenReturn(true);
//
//        DeviceSyncWorker.WorkerResult result = worker.process(makeDevice("dev1"), GROUP_ID, DEPT_ID, JOB_ID);
//
//        assertThat(result.success()).isEqualTo(1);
//        assertThat(result.failed()).isZero();
//    }
//
//    @Test
//    void process_handlerReturnsFalseOnFirstAttempt_marksAllFailedAndCountsAsFailed() {
//        // When handler returns false (not throw), it retries but eventually marks batch failed.
//        // Use a small batch and verify resultApplier.markAllFailed is called.
//        Employee emp = makeEmployee("emp1");
//
//        when(groupDeviceIVARepository.findById("dev1")).thenReturn(Optional.of(makeGroup(false)));
//        when(pageReader.nextPage(GROUP_ID, DEPT_ID, null)).thenReturn(List.of(emp));
//        // handler always returns false → all retries fail → markAllFailed called
//        when(httpDeviceHandler.handle(any(), any(), any(), any(), any())).thenReturn(false);
//
//        DeviceSyncWorker.WorkerResult result = worker.process(makeDevice("dev1"), GROUP_ID, DEPT_ID, JOB_ID);
//
//        assertThat(result.failed()).isEqualTo(1);
//        verify(resultApplier).markAllFailed(eq("dev1"), anyMap());
//    }
//
//    // ── helpers ───────────────────────────────────────────────────────────────
//
//    private DeviceIVA makeDevice(String id) {
//        DeviceIVA d = new DeviceIVA();
//        d.setId(id);
//        d.setCamUsername("admin");
//        d.setCamPassword("pass");
//        return d;
//    }
//
//    private GroupDeviceIVA makeGroup(boolean mqtt) {
//        GroupDeviceIVA g = new GroupDeviceIVA();
//        g.setMqttServer(mqtt);
//        g.setCamAppAddr("10.0.0.1");
//        return g;
//    }
//
//    private Employee makeEmployee(String id) {
//        Employee e = new Employee();
//        e.setId(id);
//        e.setUsername(id);
//        return e;
//    }
//}
