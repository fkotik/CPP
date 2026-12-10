package ru.cpp.backend.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.cpp.backend.api.ApiAsserts.statusIn;

/** Ветеринарные записи: создаёт только Ветврач, не в закрытой партии. */
class VetTreatmentApiTest extends AbstractApiTest {

    private final LocalDate today = LocalDate.now();

    private String url(int batchId) {
        return "/api/batches/" + batchId + "/vet-treatments";
    }

    private static String q(String s) {
        return s == null ? "null" : "\"" + s + "\"";
    }

    private String body(String type, String drug, String dosage) {
        return "{\"treatmentDate\":\"" + today + "\",\"treatmentType\":" + q(type)
                + ",\"drugName\":" + q(drug) + ",\"dosage\":" + q(dosage)
                + ",\"method\":\"Подкожно\",\"notes\":\"Тест\"}";
    }

    private int count(int batchId) {
        return queryInt("SELECT count(*) FROM vet_treatment WHERE batch_id = ?", batchId);
    }

    // ---------- создание ----------

    @Test
    void vet_createsVaccination() throws Exception {
        int id = createBatch("AT-V-001", "GROWING", 10);

        postJson(login("vet"), url(id), body("VACCINATION", "Нобилис ND", "0,5 мл"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.treatmentType").value("VACCINATION"))
                .andExpect(jsonPath("$.treatmentTypeLabel").value("Вакцинация"))
                .andExpect(jsonPath("$.drugName").value("Нобилис ND"));

        assertThat(count(id)).isEqualTo(1);
        // Ответственный берётся из сессии
        assertThat(queryInt("SELECT responsible_user_id FROM vet_treatment WHERE batch_id = ?", id))
                .isEqualTo(queryInt("SELECT user_id FROM app_user WHERE login = 'vet'"));
    }

    @Test
    void examination_doesNotRequireDrug() throws Exception {
        int id = createBatch("AT-V-002", "GROWING", 10);

        postJson(login("vet"), url(id), body("EXAMINATION", null, null)).andExpect(status().isCreated());
        postJson(login("vet"), url(id), body("DIAGNOSTICS", null, null)).andExpect(status().isCreated());

        assertThat(count(id)).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"VACCINATION", "TREATMENT"})
    void vaccinationAndTreatment_requireDrug(String type) throws Exception {
        int id = createBatch("AT-V-003", "GROWING", 10);

        postJson(login("vet"), url(id), body(type, null, null)).andExpect(statusIn(409, 422));

        assertThat(count(id)).isZero();
    }

    @Test
    void unknownType_returns400() throws Exception {
        int id = createBatch("AT-V-004", "GROWING", 10);

        postJson(login("vet"), url(id), body("ABC", null, null)).andExpect(status().isBadRequest());

        assertThat(count(id)).isZero();
    }

    @Test
    void missingRequiredFields_return422() throws Exception {
        int id = createBatch("AT-V-005", "GROWING", 10);

        postJson(login("vet"), url(id), "{}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.fieldErrors").exists());
    }

    // ---------- статусы: запрещено только в закрытой партии ----------

    @ParameterizedTest
    @CsvSource({"PLANTING,201", "GROWING,201", "WEIGHING,201", "SLAUGHTER,201", "CLOSED,409"})
    void notAllowedInClosedBatch(String batchStatus, int expectedHttp) throws Exception {
        int id = createBatch("AT-V-006", batchStatus, 10);

        postJson(login("vet"), url(id), body("EXAMINATION", null, null)).andExpect(status().is(expectedHttp));

        assertThat(count(id)).isEqualTo(expectedHttp == 201 ? 1 : 0);
    }

    @Test
    void unknownBatch_returns404() throws Exception {
        postJson(login("vet"), url(999999), body("EXAMINATION", null, null)).andExpect(status().isNotFound());
    }

    // ---------- просмотр ----------

    @ParameterizedTest
    @ValueSource(strings = {"tech", "vet", "otk", "boss"})
    void viewRoles_canReadList(String login) throws Exception {
        int id = createBatch("AT-V-007", "GROWING", 10);
        postJson(login("vet"), url(id), body("EXAMINATION", null, null)).andExpect(status().isCreated());

        getAs(login(login), url(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void admin_cannotReadList_403() throws Exception {
        int id = createBatch("AT-V-008", "GROWING", 10);
        getAs(login("admin"), url(id)).andExpect(status().isForbidden());
    }

    // ---------- права на создание ----------

    @ParameterizedTest
    @ValueSource(strings = {"tech", "otk", "boss", "admin"})
    void otherRoles_cannotCreate_403(String login) throws Exception {
        int id = createBatch("AT-V-009", "GROWING", 10);

        postJson(login(login), url(id), body("EXAMINATION", null, null)).andExpect(status().isForbidden());

        assertThat(count(id)).isZero();
    }

    @Test
    void anonymous_401() throws Exception {
        int id = createBatch("AT-V-010", "GROWING", 10);
        postJson(null, url(id), body("EXAMINATION", null, null)).andExpect(status().isUnauthorized());
    }
}