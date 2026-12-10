package ru.cpp.backend.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.cpp.backend.api.ApiAsserts.assertNum;
import static ru.cpp.backend.api.ApiAsserts.statusIn;

/** Результаты убоя: вводит ОТК, партия в статусе SLAUGHTER, одна запись на партию. Веса в кг. */
class SlaughterApiTest extends AbstractApiTest {

    private final LocalDate today = LocalDate.now();

    private String url(int batchId) {
        return "/api/batches/" + batchId + "/slaughter-result";
    }

    /** defect == null -> поле "defectCount": null (необязательное). */
    private String body(int actualCount, String live, String product, String quality, Integer defect) {
        return "{\"slaughterDate\":\"" + today + "\",\"actualCount\":" + actualCount
                + ",\"finalLiveWeight\":" + live + ",\"productOutputWeight\":" + product
                + ",\"qualityResult\":\"" + quality + "\",\"defectCount\":" + defect + "}";
    }

    private String validBody() {
        return body(19000, "40000.00", "30000.00", "COMPLIANT", null);
    }

    private int count(int batchId) {
        return queryInt("SELECT count(*) FROM slaughter_result WHERE batch_id = ?", batchId);
    }

    // ---------- создание и расчёт ----------

    @Test
    void otk_createsResult_serverCalculatesSurvivalAndYield() throws Exception {
        int id = createBatch("AT-S-001", "SLAUGHTER", 42);

        MvcResult r = postJson(login("otk"), url(id), validBody())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.actualCount").value(19000))
                .andExpect(jsonPath("$.qualityResult").value("COMPLIANT"))
                .andExpect(jsonPath("$.qualityResultLabel").value("Соответствует"))
                .andExpect(jsonPath("$.defectCount").value(org.hamcrest.Matchers.nullValue()))   // необязательное поле не передали
                .andReturn();

        assertNum(r, "$.survivalRatePercent", "95");   // 19000 / 20000
        assertNum(r, "$.productYieldPercent", "75");   // 30000 / 40000
        assertThat(count(id)).isEqualTo(1);
        assertThat(queryInt("SELECT responsible_user_id FROM slaughter_result WHERE batch_id = ?", id))
                .isEqualTo(queryInt("SELECT user_id FROM app_user WHERE login = 'otk'"));
    }

    @Test
    void defectCount_isSavedWhenProvided() throws Exception {
        int id = createBatch("AT-S-002", "SLAUGHTER", 42);

        postJson(login("otk"), url(id), body(19000, "40000.00", "30000.00", "WITH_REMARKS", 12))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defectCount").value(12))
                .andExpect(jsonPath("$.qualityResult").value("WITH_REMARKS"));
    }

    @Test
    void secondResultForSameBatch_isRejected409() throws Exception {
        int id = createBatch("AT-S-003", "SLAUGHTER", 42);
        MockHttpSession otk = login("otk");
        postJson(otk, url(id), validBody()).andExpect(status().isCreated());

        postJson(otk, url(id), validBody()).andExpect(status().isConflict());

        assertThat(count(id)).isEqualTo(1);
    }

    // ---------- чтение ----------

    @Test
    void get_returns204_whenNoResult_and200_afterCreate() throws Exception {
        int id = createBatch("AT-S-004", "SLAUGHTER", 42);

        getAs(login("boss"), url(id)).andExpect(status().isNoContent());

        postJson(login("otk"), url(id), validBody()).andExpect(status().isCreated());

        getAs(login("boss"), url(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actualCount").value(19000));
    }

    // ---------- статусы ----------

    @ParameterizedTest
    @CsvSource({"PLANTING", "GROWING", "WEIGHING", "CLOSED"})
    void allowedOnlyInSlaughterStatus(String batchStatus) throws Exception {
        int id = createBatch("AT-S-005", batchStatus, 42);

        postJson(login("otk"), url(id), validBody()).andExpect(status().isConflict());

        assertThat(count(id)).isZero();
    }

    // ---------- preview ----------

    @Test
    void preview_returns200_andDoesNotSave() throws Exception {
        int id = createBatch("AT-S-006", "SLAUGHTER", 42);

        getAs(login("otk"), url(id)
                + "/preview?actualCount=19000&finalLiveWeight=40000&productOutputWeight=30000")
                .andExpect(status().isOk());

        assertThat(count(id)).isZero();
    }

    // ---------- валидация и бизнес-правила ----------

    @Test
    void invalidFields_return422_andNothingSaved() throws Exception {
        int id = createBatch("AT-S-007", "SLAUGHTER", 42);
        MockHttpSession otk = login("otk");

        postJson(otk, url(id), "{}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.fieldErrors").exists());
        postJson(otk, url(id), body(0, "40000.00", "30000.00", "COMPLIANT", null))
                .andExpect(status().isUnprocessableEntity());                       // голов < 1
        postJson(otk, url(id), body(19000, "40000.005", "30000.00", "COMPLIANT", null))
                .andExpect(status().isUnprocessableEntity());                       // 3 знака после запятой
        postJson(otk, url(id), body(19000, "40000.00", "-1", "COMPLIANT", null))
                .andExpect(status().isUnprocessableEntity());                       // отрицательная масса
        postJson(otk, url(id), body(19000, "40000.00", "30000.00", "COMPLIANT", -1))
                .andExpect(status().isUnprocessableEntity());                       // дефекты < 0

        assertThat(count(id)).isZero();
    }

    @Test
    void unknownQualityResult_returns400() throws Exception {
        int id = createBatch("AT-S-008", "SLAUGHTER", 42);

        postJson(login("otk"), url(id), body(19000, "40000.00", "30000.00", "XYZ", null))
                .andExpect(status().isBadRequest());
    }

    @Test
    void actualCountAboveInitial_isRejected() throws Exception {
        int id = createBatch("AT-S-009", "SLAUGHTER", 42);   // в партии 20000 голов

        postJson(login("otk"), url(id), body(20001, "40000.00", "30000.00", "COMPLIANT", null))
                .andExpect(statusIn(409, 422));
        assertThat(count(id)).isZero();
    }

    @Test
    void productAboveLiveWeight_isRejected() throws Exception {
        int id = createBatch("AT-S-010", "SLAUGHTER", 42);

        postJson(login("otk"), url(id), body(19000, "40000.00", "40000.01", "COMPLIANT", null))
                .andExpect(statusIn(409, 422));
        assertThat(count(id)).isZero();
    }

    @Test
    void unknownBatch_returns404() throws Exception {
        postJson(login("otk"), url(999999), validBody()).andExpect(status().isNotFound());
    }

    // ---------- права ----------

    @ParameterizedTest
    @ValueSource(strings = {"tech", "vet", "boss", "admin"})
    void otherRoles_cannotCreateOrPreview_403(String login) throws Exception {
        int id = createBatch("AT-S-011", "SLAUGHTER", 42);
        MockHttpSession s = login(login);

        postJson(s, url(id), validBody()).andExpect(status().isForbidden());
        getAs(s, url(id) + "/preview?actualCount=19000&finalLiveWeight=40000&productOutputWeight=30000")
                .andExpect(status().isForbidden());
        assertThat(count(id)).isZero();
    }

    @Test
    void anonymous_401() throws Exception {
        int id = createBatch("AT-S-012", "SLAUGHTER", 42);
        postJson(null, url(id), validBody()).andExpect(status().isUnauthorized());
    }
}