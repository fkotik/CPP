package ru.cpp.backend.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.cpp.backend.api.ApiAsserts.idOf;
import static ru.cpp.backend.api.ApiAsserts.statusIn;

/** POST /api/batches: создание партии (только Технолог). */
class BatchCreateApiTest extends AbstractApiTest {

    private static final String URL = "/api/batches";
    private final LocalDate today = LocalDate.now();

    // ---------- вспомогательное ----------

    private int houseId() {
        return queryInt("SELECT min(house_id) FROM poultry_house");
    }

    private int capacity() {
        return queryInt("SELECT capacity FROM poultry_house WHERE house_id = ?", houseId());
    }

    private int userId(String login) {
        return queryInt("SELECT user_id FROM app_user WHERE login = ?", login);
    }

    private int batchCount() {
        return queryInt("SELECT count(*) FROM batch");
    }

    /** JSON запроса. Вес всегда 2400 г, поставщик фиксированный. number == null -> "batchNumber": null. */
    private String body(boolean auto, String number, int houseId, int count,
                        LocalDate planting, LocalDate slaughter, String cross) {
        return """
                {"autoNumber":%s,"batchNumber":%s,"houseId":%d,"plantingDate":"%s","initialCount":%d,
                 "sourceSupplier":"Тестовый поставщик","crossBreed":"%s","plannedWeight":2400,
                 "plannedSlaughterDate":"%s"}
                """.formatted(auto, number == null ? "null" : "\"" + number + "\"",
                houseId, planting, count, cross, slaughter);
    }

    private String validBody(String number) {
        return body(false, number, houseId(), 1000, today, today.plusDays(42), "Ross 308");
    }

    // ---------- успешное создание ----------

    @Test
    void technologist_createsBatchWithManualNumber() throws Exception {
        MockHttpSession tech = login("tech");

        MvcResult r = postJson(tech, URL, validBody("AT-C-001"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.batchNumber").value("AT-C-001"))
                .andExpect(jsonPath("$.status").value("PLANTING"))
                .andReturn();

        // Проверяем и ответ, и саму БД: автором записан тот, кто вошёл в систему
        int id = idOf(r);
        assertThat(queryInt("SELECT created_by FROM batch WHERE batch_id = ?", id)).isEqualTo(userId("tech"));
        assertThat(queryInt("SELECT initial_count FROM batch WHERE batch_id = ?", id)).isEqualTo(1000);
    }

    @Test
    void autoNumber_generatesNumbersInFormat_andTheyDiffer() throws Exception {
        MockHttpSession tech = login("tech");
        String json = body(true, null, houseId(), 1000, today, today.plusDays(42), "Ross 308");

        int id1 = idOf(postJson(tech, URL, json).andExpect(status().isCreated()).andReturn());
        int id2 = idOf(postJson(tech, URL, json).andExpect(status().isCreated()).andReturn());

        String n1 = jdbc.queryForObject("SELECT batch_number FROM batch WHERE batch_id = ?", String.class, id1);
        String n2 = jdbc.queryForObject("SELECT batch_number FROM batch WHERE batch_id = ?", String.class, id2);
        // Русский текст сверяем через БД, а не через тело ответа (кодировка MockMvc)
        assertThat(n1).matches("Б-\\d{4}-\\d{3}");
        assertThat(n2).matches("Б-\\d{4}-\\d{3}");
        assertThat(n1).isNotEqualTo(n2);
    }

    @Test
    void createdBatch_cardShowsRightsOfCurrentUser() throws Exception {
        int id = idOf(postJson(login("tech"), URL, validBody("AT-C-002"))
                .andExpect(status().isCreated()).andReturn());

        // Технолог может перевести Посадка -> Выращивание, ветврач нет (canAdvance зависит от пользователя)
        getAs(login("tech"), URL + "/" + id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canAdvance").value(true))
                .andExpect(jsonPath("$.nextStatus").value("GROWING"))
                .andExpect(jsonPath("$.ageDays").value(0));
        getAs(login("vet"), URL + "/" + id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canAdvance").value(false));
    }

    // ---------- вместимость: только initial_count <= capacity ----------

    @Test
    void initialCountEqualToCapacity_isAllowed() throws Exception {
        postJson(login("tech"), URL, body(false, "AT-C-003", houseId(), capacity(),
                today, today.plusDays(42), "Ross 308"))
                .andExpect(status().isCreated());
    }

    @Test
    void initialCountAboveCapacity_isRejected() throws Exception {
        postJson(login("tech"), URL, body(false, "AT-C-004", houseId(), capacity() + 1,
                today, today.plusDays(42), "Ross 308"))
                .andExpect(statusIn(409, 422));
        assertThat(batchCount()).isZero();
    }

    // ---------- отказы ----------

    @Test
    void duplicateNumber_isRejected_andOnlyOneRowRemains() throws Exception {
        MockHttpSession tech = login("tech");
        postJson(tech, URL, validBody("AT-C-005")).andExpect(status().isCreated());

        postJson(tech, URL, validBody("AT-C-005")).andExpect(statusIn(409, 422));

        assertThat(queryInt("SELECT count(*) FROM batch WHERE batch_number = 'AT-C-005'")).isEqualTo(1);
    }

    @Test
    void emptyBody_returns422_withFieldErrors() throws Exception {
        postJson(login("tech"), URL, "{}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.fieldErrors").exists());
        assertThat(batchCount()).isZero();
    }

    @Test
    void manualNumberMissing_isRejected() throws Exception {
        postJson(login("tech"), URL, body(false, null, houseId(), 1000, today, today.plusDays(42), "Ross 308"))
                .andExpect(statusIn(409, 422));
        assertThat(batchCount()).isZero();
    }

    @Test
    void slaughterDateBeforePlanting_isRejected() throws Exception {
        postJson(login("tech"), URL, body(false, "AT-C-006", houseId(), 1000,
                today, today.minusDays(1), "Ross 308"))
                .andExpect(statusIn(409, 422));   // главное: не 500 от CHECK в БД
        assertThat(batchCount()).isZero();
    }

    @Test
    void unknownCross_isRejected() throws Exception {
        postJson(login("tech"), URL, body(false, "AT-C-007", houseId(), 1000,
                today, today.plusDays(42), "Foo 000"))
                .andExpect(statusIn(409, 422));
        assertThat(batchCount()).isZero();
    }

    @Test
    void unknownHouse_isRejected() throws Exception {
        postJson(login("tech"), URL, body(false, "AT-C-008", 999999, 1000,
                today, today.plusDays(42), "Ross 308"))
                .andExpect(statusIn(404, 409, 422));
        assertThat(batchCount()).isZero();
    }

    // ---------- права ----------

    @ParameterizedTest
    @ValueSource(strings = {"vet", "otk", "boss", "admin"})
    void otherRoles_cannotCreate_403(String login) throws Exception {
        postJson(login(login), URL, validBody("AT-C-009")).andExpect(status().isForbidden());
        assertThat(batchCount()).isZero();
    }

    @Test
    void anonymous_cannotCreate_401() throws Exception {
        postJson(null, URL, validBody("AT-C-010")).andExpect(status().isUnauthorized());
        assertThat(batchCount()).isZero();
    }
}