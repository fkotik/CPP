package ru.cpp.backend.api;

import org.junit.jupiter.api.BeforeEach;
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

/**
 * Контрольные взвешивания. Партия из createBatch: Ross 308, возраст 28 дней.
 * Норматив Ross 308 на 28 день = 1590 г (таблица growth_norm), порог тревоги |откл| > 5 %.
 */
class WeighingApiTest extends AbstractApiTest {

    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void normsExist() {
        // Нормативы должны быть в тестовой БД (их кладёт миграция). Без них все расчёты бессмысленны.
        assertThat(queryInt("SELECT count(*) FROM growth_norm"))
                .as("Таблица growth_norm пуста в cpp_test: тесты взвешивания неприменимы")
                .isPositive();
    }

    private String url(int batchId) {
        return "/api/batches/" + batchId + "/weighings";
    }

    private String body(LocalDate date, int sample, String weight) {
        return "{\"weighingDate\":\"" + date + "\",\"sampleSize\":" + sample
                + ",\"actualAvgWeight\":" + weight + "}";
    }

    private int count(int batchId) {
        return queryInt("SELECT count(*) FROM control_weighing WHERE batch_id = ?", batchId);
    }

    // ---------- расчёт на сервере ----------

    @Test
    void create_serverCalculatesAgePlanAndDeviation() throws Exception {
        int id = createBatch("AT-W-001", "GROWING", 28);

        MvcResult r = postJson(login("tech"), url(id), body(today, 100, "1450"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ageDays").value(28))
                .andExpect(jsonPath("$.sampleSize").value(100))
                .andExpect(jsonPath("$.alert").value(true))
                .andReturn();

        assertNum(r, "$.plannedAvgWeight", "1590");
        assertNum(r, "$.deviationAbsolute", "-140");     // 1450 - 1590
        assertNum(r, "$.deviationPercent", "-8.81");     // -140 / 1590 * 100

        assertThat(count(id)).isEqualTo(1);
        // ответственный берётся из сессии, а не из запроса
        assertThat(queryInt("SELECT responsible_user_id FROM control_weighing WHERE batch_id = ?", id))
                .isEqualTo(queryInt("SELECT user_id FROM app_user WHERE login = 'tech'"));
    }

    @Test
    void actualEqualsNorm_noDeviation_noAlert() throws Exception {
        int id = createBatch("AT-W-002", "GROWING", 28);

        MvcResult r = postJson(login("tech"), url(id), body(today, 100, "1590"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.alert").value(false))
                .andReturn();
        assertNum(r, "$.deviationAbsolute", "0");
        assertNum(r, "$.deviationPercent", "0");
    }

    /** Граница порога 5 %: 5 % от 1590 = 79.5 г. Тревога только при |откл| > 5 %. */
    @ParameterizedTest
    @CsvSource({"1511,false", "1510,true", "1669,false", "1670,true"})
    void alertThreshold_isStrictlyMoreThanFivePercent(String weight, boolean expectedAlert) throws Exception {
        int id = createBatch("AT-W-003", "GROWING", 28);

        postJson(login("tech"), url(id), body(today, 100, weight))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.alert").value(expectedAlert));
    }

    // ---------- статусы партии ----------

    @ParameterizedTest
    @CsvSource({"GROWING,201", "WEIGHING,201", "PLANTING,409", "SLAUGHTER,409", "CLOSED,409"})
    void weighingAllowedOnlyInGrowingAndWeighing(String batchStatus, int expectedHttp) throws Exception {
        int id = createBatch("AT-W-004", batchStatus, 28);

        postJson(login("tech"), url(id), body(today, 100, "1500")).andExpect(status().is(expectedHttp));

        assertThat(count(id)).isEqualTo(expectedHttp == 201 ? 1 : 0);
    }

    // ---------- preview ----------

    @Test
    void preview_returns200_andDoesNotSave() throws Exception {
        int id = createBatch("AT-W-005", "GROWING", 28);

        getAs(login("tech"), url(id) + "/preview?weighingDate=" + today + "&actualAvgWeight=1450")
                .andExpect(status().isOk());

        assertThat(count(id)).isZero();
    }

    @Test
    void preview_withoutRequiredParam_isClientError() throws Exception {
        int id = createBatch("AT-W-006", "GROWING", 28);

        getAs(login("tech"), url(id) + "/preview?weighingDate=" + today)
                .andExpect(statusIn(400, 422));
    }

    // ---------- валидация ----------

    @Test
    void invalidFields_return422_andNothingSaved() throws Exception {
        int id = createBatch("AT-W-007", "GROWING", 28);
        MockHttpSession tech = login("tech");

        postJson(tech, url(id), "{}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.fieldErrors").exists());
        postJson(tech, url(id), body(today, 0, "1450")).andExpect(status().isUnprocessableEntity());
        postJson(tech, url(id), body(today, 100, "0")).andExpect(status().isUnprocessableEntity());
        postJson(tech, url(id), body(today, 100, "10001")).andExpect(status().isUnprocessableEntity());

        assertThat(count(id)).isZero();
    }

    @Test
    void brokenJson_returns400() throws Exception {
        int id = createBatch("AT-W-008", "GROWING", 28);
        postJson(login("tech"), url(id), "{ это не json").andExpect(status().isBadRequest());
    }

    @Test
    void dateBeforePlanting_isRejected() throws Exception {
        int id = createBatch("AT-W-009", "GROWING", 28);

        postJson(login("tech"), url(id), body(today.minusDays(29), 100, "1500"))
                .andExpect(statusIn(409, 422));
        assertThat(count(id)).isZero();
    }

    @Test
    void unknownBatch_returns404() throws Exception {
        postJson(login("tech"), url(999999), body(today, 100, "1500")).andExpect(status().isNotFound());
    }

    // ---------- список ----------

    @Test
    void list_isSortedByDateAscending_andVisibleToBoss() throws Exception {
        int id = createBatch("AT-W-010", "GROWING", 28);
        MockHttpSession tech = login("tech");
        postJson(tech, url(id), body(today.minusDays(7), 100, "960")).andExpect(status().isCreated());
        postJson(tech, url(id), body(today, 100, "1590")).andExpect(status().isCreated());

        getAs(login("boss"), url(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].ageDays").value(21))
                .andExpect(jsonPath("$[1].ageDays").value(28));
    }

    // ---------- права ----------

    @ParameterizedTest
    @ValueSource(strings = {"vet", "otk", "boss", "admin"})
    void otherRoles_cannotCreateOrPreview_403(String login) throws Exception {
        int id = createBatch("AT-W-011", "GROWING", 28);
        MockHttpSession s = login(login);

        postJson(s, url(id), body(today, 100, "1500")).andExpect(status().isForbidden());
        getAs(s, url(id) + "/preview?weighingDate=" + today + "&actualAvgWeight=1500")
                .andExpect(status().isForbidden());
        assertThat(count(id)).isZero();
    }

    @Test
    void anonymous_401() throws Exception {
        int id = createBatch("AT-W-012", "GROWING", 28);
        postJson(null, url(id), body(today, 100, "1500")).andExpect(status().isUnauthorized());
        getAs(null, url(id)).andExpect(status().isUnauthorized());
    }
}