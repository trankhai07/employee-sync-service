package com.vht.iva.sync.service;

import com.vht.iva.sync.model.FaceDepotEmployee;
import com.vht.iva.sync.repository.FaceDepotEmployeeRepository;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ResultApplierTest {

    @Mock
    private FaceDepotEmployeeRepository repo;

    @InjectMocks
    private ResultApplier applier;

    private static final String DEVICE_ID = "dev1";
    private static final String EMP_ID = "emp1";
    private static final String USERNAME = "user1";

    // ── apply() ───────────────────────────────────────────────────────────────

    @Test
    void apply_emptyImageCode_marksSuccess() {
        when(repo.findByDeviceIdAndEmployeeId(DEVICE_ID, EMP_ID)).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(i -> i.getArguments()[0]);

        JSONObject response = responseWith("detail", detail(USERNAME, ""));
        applier.apply(response, DEVICE_ID, "detail", Map.of(USERNAME, EMP_ID));

        assertSavedSync(true);
    }

    @Test
    void apply_nonEmptyImageCode_marksFailure() {
        when(repo.findByDeviceIdAndEmployeeId(DEVICE_ID, EMP_ID)).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(i -> i.getArguments()[0]);

        JSONObject response = responseWith("detail", detail(USERNAME, "ERROR_001"));
        applier.apply(response, DEVICE_ID, "detail", Map.of(USERNAME, EMP_ID));

        assertSavedSync(false);
    }

    @Test
    void apply_missingDetailKey_marksAllFailed() {
        when(repo.findByDeviceIdAndEmployeeId(DEVICE_ID, EMP_ID)).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(i -> i.getArguments()[0]);

        JSONObject response = new JSONObject().put("other", "value");
        applier.apply(response, DEVICE_ID, "detail", Map.of(USERNAME, EMP_ID));

        assertSavedSync(false);
    }

    @Test
    void apply_unknownPersonId_skipsUpsert() {
        JSONObject response = responseWith("detail", detail("ghost_user", ""));
        applier.apply(response, DEVICE_ID, "detail", Map.of(USERNAME, EMP_ID));

        verifyNoInteractions(repo);
    }

    @Test
    void apply_existingRecord_updatedNotCreated() {
        FaceDepotEmployee existing = new FaceDepotEmployee();
        existing.setDeviceId(DEVICE_ID);
        existing.setEmployeeId(EMP_ID);
        existing.setSync(false);

        when(repo.findByDeviceIdAndEmployeeId(DEVICE_ID, EMP_ID)).thenReturn(Optional.of(existing));
        when(repo.save(any())).thenAnswer(i -> i.getArguments()[0]);

        JSONObject response = responseWith("detail", detail(USERNAME, ""));
        applier.apply(response, DEVICE_ID, "detail", Map.of(USERNAME, EMP_ID));

        ArgumentCaptor<FaceDepotEmployee> captor = ArgumentCaptor.forClass(FaceDepotEmployee.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue()).isSameAs(existing);
        assertThat(captor.getValue().getSync()).isTrue();
    }

    @Test
    void apply_multipleEmployees_upsertsEach() {
        when(repo.findByDeviceIdAndEmployeeId(eq(DEVICE_ID), any())).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(i -> i.getArguments()[0]);

        JSONArray details = new JSONArray()
                .put(detail("u1", ""))
                .put(detail("u2", "ERR"));
        JSONObject response = new JSONObject().put("detail", details);

        applier.apply(response, DEVICE_ID, "detail", Map.of("u1", "e1", "u2", "e2"));

        verify(repo, times(2)).save(any());
    }

    // ── markOne() ─────────────────────────────────────────────────────────────

    @Test
    void markOne_success_savesSuccessRecord() {
        when(repo.findByDeviceIdAndEmployeeId(DEVICE_ID, EMP_ID)).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(i -> i.getArguments()[0]);

        applier.markOne(DEVICE_ID, EMP_ID, true);

        assertSavedSync(true);
    }

    @Test
    void markOne_failure_savesFailedRecord() {
        when(repo.findByDeviceIdAndEmployeeId(DEVICE_ID, EMP_ID)).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(i -> i.getArguments()[0]);

        applier.markOne(DEVICE_ID, EMP_ID, false);

        assertSavedSync(false);
    }

    // ── markAllFailed() ───────────────────────────────────────────────────────

    @Test
    void markAllFailed_savesFailedForAllEmployees() {
        when(repo.findByDeviceIdAndEmployeeId(any(), any())).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(i -> i.getArguments()[0]);

        applier.markAllFailed(DEVICE_ID, Map.of("u1", "e1", "u2", "e2"));

        ArgumentCaptor<FaceDepotEmployee> captor = ArgumentCaptor.forClass(FaceDepotEmployee.class);
        verify(repo, times(2)).save(captor.capture());
        captor.getAllValues().forEach(r -> assertThat(r.getSync()).isFalse());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private JSONObject detail(String personId, String imageCode) {
        return new JSONObject()
                .put("person_id", personId)
                .put("person_name", "Test User")
                .put("image", new JSONArray().put(new JSONObject().put("code", imageCode)));
    }

    private JSONObject responseWith(String key, JSONObject detailEntry) {
        return new JSONObject().put(key, new JSONArray().put(detailEntry));
    }

    private void assertSavedSync(boolean expectedSync) {
        ArgumentCaptor<FaceDepotEmployee> captor = ArgumentCaptor.forClass(FaceDepotEmployee.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().getSync()).isEqualTo(expectedSync);
    }
}
