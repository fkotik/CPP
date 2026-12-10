package ru.cpp.backend.api;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IntegrationApiTest extends AbstractApiTest {

    private static final String KEY = "test-key"; // из application-test.properties
    private static final String INDICATORS = "/api/integration/indicators";
    private static final String INCIDENTS = "/api/integration/incidents";

    /** Базовый момент времени: 5 часов назад, без долей секунды. */
    private final OffsetDateTime base =
            OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS).minusHours(5);

    // ---------- конструкторы JSON ----------

    private static String iso(OffsetDateTime t) {
        return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(t);
    }

    private static String ind(String batch, String type, Object value, OffsetDateTime at) {
        return """
                {"batchNumber":"%s","indicatorType":"%s","value":%s,"unit":"C","measuredAt":"%s"}"""
                .formatted(batch, type, value, iso(at));
    }

    private static String inc(String externalId, String batch, String status, OffsetDateTime at) {
        return """
                {"externalId":"%s","batchNumber":"%s","incidentType":"TEMPERATURE_HIGH",
                 "description":"Temperature is too high","status":"%s","occurredAt":"%s"}"""
                .formatted(externalId, batch, status, iso(at));
    }

    private static String items(String... items) {
        return "{\"items\":[" + String.join(",", items) + "]}";
    }

    /** Запрос от "СЦ": key == null значит без заголовка X-API-Key. Сессии нет. */
    private ResultActions send(String key, String url, String json) throws Exception {
        var request = MockMvcRequestBuilders.post(url)
                .contentType(APPLICATION_JSON).characterEncoding("UTF-8").content(json);
        if (key != null) {
            request.header("X-API-Key", key);
        }
        return mvc.perform(request);
    }

    // ---------- защита ключом ----------

    @Test
    void noKey_returns401() throws Exception {
        send(null, INDICATORS, items()).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongKey_returns401() throws Exception {
        send("wrong", INDICATORS, items()).andExpect(status().isUnauthorized());
    }

    @Test
    void userSession_doesNotGiveAccessToIntegration() throws Exception {
        MockHttpSession tech = login("tech");
        postJson(tech, INDICATORS, items()).andExpect(status().isUnauthorized());
    }

    @Test
    void apiKey_doesNotGiveAccessToMainApi() throws Exception {
        mvc.perform(MockMvcRequestBuilders.get("/api/batches").header("X-API-Key", KEY))
                .andExpect(status().isUnauthorized());
    }

    // ---------- показатели ----------

    @Test
    void indicator_savedOnce_secondSendIsDuplicate() throws Exception {
        createBatch("TEST-IND", "GROWING", 10);
        String body = items(ind("TEST-IND", "TEMPERATURE", "23.5", base));

        send(KEY, INDICATORS, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(1))
                .andExpect(jsonPath("$.saved").value(1))
                .andExpect(jsonPath("$.duplicates").value(0))
                .andExpect(jsonPath("$.rejected.length()").value(0));

        send(KEY, INDICATORS, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saved").value(0))
                .andExpect(jsonPath("$.duplicates").value(1));

        assertThat(queryInt("SELECT count(*) FROM indicator")).isEqualTo(1);
    }

    @Test
    void indicator_firstValueWins() throws Exception {
        createBatch("TEST-FIRST", "GROWING", 10);
        send(KEY, INDICATORS, items(ind("TEST-FIRST", "TEMPERATURE", "23.5", base))).andExpect(status().isOk());
        send(KEY, INDICATORS, items(ind("TEST-FIRST", "TEMPERATURE", "99", base)))
                .andExpect(jsonPath("$.duplicates").value(1));

        BigDecimal stored = jdbc.queryForObject("SELECT value FROM indicator", BigDecimal.class);
        assertThat(stored).isEqualByComparingTo("23.5"); // в БД 23.5000: сравниваем через compareTo
    }

    @Test
    void indicator_sourceSystemComesFromServerSettings() throws Exception {
        createBatch("TEST-SRC", "GROWING", 10);
        send(KEY, INDICATORS, items(ind("TEST-SRC", "TEMPERATURE", "20", base))).andExpect(status().isOk());

        String source = jdbc.queryForObject("SELECT source_system FROM indicator", String.class);
        assertThat(source).isEqualTo("SITUATION_CENTER");
    }

    @Test
    void indicator_sameTimeDifferentType_areNotDuplicates() throws Exception {
        createBatch("TEST-TYPES", "GROWING", 10);
        send(KEY, INDICATORS, items(
                ind("TEST-TYPES", "TEMPERATURE", "20", base),
                ind("TEST-TYPES", "HUMIDITY", "60", base)))
                .andExpect(jsonPath("$.saved").value(2));
    }

    @Test
    void indicator_unknownBatch_isRejected() throws Exception {
        send(KEY, INDICATORS, items(ind("TEST-NOPE", "TEMPERATURE", "20", base)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saved").value(0))
                .andExpect(jsonPath("$.rejected[0].index").value(0))
                .andExpect(jsonPath("$.rejected[0].reason", containsString("TEST-NOPE")));
    }

    @Test
    void indicator_futureTime_isRejected() throws Exception {
        createBatch("TEST-FUT", "GROWING", 10);
        OffsetDateTime tomorrow = OffsetDateTime.now(ZoneOffset.UTC).plusDays(1);

        send(KEY, INDICATORS, items(ind("TEST-FUT", "TEMPERATURE", "20", tomorrow)))
                .andExpect(jsonPath("$.saved").value(0))
                .andExpect(jsonPath("$.rejected.length()").value(1));
    }

    @Test
    void indicator_missingUnit_isRejected() throws Exception {
        createBatch("TEST-UNIT", "GROWING", 10);
        String noUnit = """
                {"batchNumber":"TEST-UNIT","indicatorType":"TEMPERATURE","value":20,"measuredAt":"%s"}"""
                .formatted(iso(base));

        send(KEY, INDICATORS, items(noUnit))
                .andExpect(jsonPath("$.saved").value(0))
                .andExpect(jsonPath("$.rejected.length()").value(1));
    }

    @Test
    void indicator_badTypeCode_isRejected() throws Exception {
        createBatch("TEST-CODE", "GROWING", 10);
        send(KEY, INDICATORS, items(ind("TEST-CODE", "bad type!", "20", base)))
                .andExpect(jsonPath("$.rejected.length()").value(1));
    }

    @Test
    void indicator_oneBadItemDoesNotBlockTheRest() throws Exception {
        createBatch("TEST-MIX", "GROWING", 10);
        String noValue = """
                {"batchNumber":"TEST-MIX","indicatorType":"TEMPERATURE","unit":"C","measuredAt":"%s"}"""
                .formatted(iso(base.plusMinutes(1)));

        send(KEY, INDICATORS, items(
                ind("TEST-MIX", "TEMPERATURE", "20", base),
                noValue,
                ind("TEST-MIX", "TEMPERATURE", "21", base.plusMinutes(2))))
                .andExpect(jsonPath("$.received").value(3))
                .andExpect(jsonPath("$.saved").value(2))
                .andExpect(jsonPath("$.rejected.length()").value(1))
                .andExpect(jsonPath("$.rejected[0].index").value(1));

        assertThat(queryInt("SELECT count(*) FROM indicator")).isEqualTo(2);
    }

    @Test
    void indicator_closedBatch_isRejected() throws Exception {
        createBatch("TEST-CLOSED", "CLOSED", 42);
        send(KEY, INDICATORS, items(ind("TEST-CLOSED", "TEMPERATURE", "20", base)))
                .andExpect(jsonPath("$.saved").value(0))
                .andExpect(jsonPath("$.rejected.length()").value(1));
    }

    @Test
    void emptyItems_returns422() throws Exception {
        send(KEY, INDICATORS, items()).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void tooManyItems_returns422() throws Exception {
        String body = "{\"items\":[" + String.join(",", Collections.nCopies(1001, "{}")) + "]}";
        send(KEY, INDICATORS, body).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void brokenDate_returns400() throws Exception {
        String body = """
                {"items":[{"batchNumber":"X","indicatorType":"TEMPERATURE","value":1,"unit":"C","measuredAt":"yesterday"}]}""";
        send(KEY, INDICATORS, body).andExpect(status().isBadRequest());
    }

    /**
     * Гонка: 8 потоков одновременно шлют ОДИН И ТОТ ЖЕ замер.
     * Защита работает на уровне СУБД (уникальный индекс + ON CONFLICT DO NOTHING),
     * поэтому в таблице обязана оказаться ровно одна строка.
     * Схема "сначала SELECT, потом INSERT" здесь иногда создавала бы дубли или падала с 500.
     */
    @Test
    void indicator_parallelIdenticalRequests_createExactlyOneRow() throws Exception {
        createBatch("TEST-RACE", "GROWING", 10);
        String body = items(ind("TEST-RACE", "TEMPERATURE", "23.5", base));

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startSignal = new CountDownLatch(1); // "стартовый пистолет": все потоки ждут его
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                startSignal.await();
                return send(KEY, INDICATORS, body).andReturn().getResponse().getStatus();
            }));
        }
        startSignal.countDown(); // старт: все потоки отправляют запрос одновременно

        for (Future<Integer> result : results) {
            assertThat(result.get(30, TimeUnit.SECONDS)).isEqualTo(200);
        }
        pool.shutdown();

        assertThat(queryInt("SELECT count(*) FROM indicator")).isEqualTo(1);
    }

    // ---------- инциденты ----------

    @Test
    void incident_lifecycle_resolvedCannotBeReopened() throws Exception {
        createBatch("TEST-INC", "GROWING", 10);

        // 1. Новый инцидент OPEN: resolved_at пустой
        send(KEY, INCIDENTS, items(inc("EXT-1", "TEST-INC", "OPEN", base)))
                .andExpect(jsonPath("$.saved").value(1));
        assertThat(queryInt("SELECT count(*) FROM incident WHERE external_id = 'EXT-1' AND resolved_at IS NULL"))
                .isEqualTo(1);

        // 2. Тот же OPEN повторно: ничего не изменилось, это дубль
        send(KEY, INCIDENTS, items(inc("EXT-1", "TEST-INC", "OPEN", base)))
                .andExpect(jsonPath("$.saved").value(0))
                .andExpect(jsonPath("$.duplicates").value(1));

        // 3. RESOLVED: статус обновился, resolved_at заполнен
        send(KEY, INCIDENTS, items(inc("EXT-1", "TEST-INC", "RESOLVED", base)))
                .andExpect(jsonPath("$.saved").value(1));
        assertThat(queryInt("SELECT count(*) FROM incident WHERE external_id = 'EXT-1' "
                + "AND status = 'RESOLVED' AND resolved_at IS NOT NULL")).isEqualTo(1);

        // 4. Опоздавшее OPEN: игнорируется, инцидент остаётся решённым
        send(KEY, INCIDENTS, items(inc("EXT-1", "TEST-INC", "OPEN", base)))
                .andExpect(jsonPath("$.saved").value(0))
                .andExpect(jsonPath("$.duplicates").value(1));
        assertThat(queryInt("SELECT count(*) FROM incident WHERE external_id = 'EXT-1' AND status = 'RESOLVED'"))
                .isEqualTo(1);
        assertThat(queryInt("SELECT count(*) FROM incident")).isEqualTo(1); // второй строки не появилось
    }

    @Test
    void incident_defaultStatusIsOpen() throws Exception {
        createBatch("TEST-DEF", "GROWING", 10);
        String noStatus = """
                {"externalId":"EXT-D","batchNumber":"TEST-DEF","incidentType":"TEMPERATURE_HIGH",
                 "description":"Something happened","occurredAt":"%s"}""".formatted(iso(base));

        send(KEY, INCIDENTS, items(noStatus)).andExpect(jsonPath("$.saved").value(1));
        assertThat(queryInt("SELECT count(*) FROM incident WHERE external_id = 'EXT-D' AND status = 'OPEN'"))
                .isEqualTo(1);
    }

    @Test
    void incident_invalidStatus_isRejected() throws Exception {
        createBatch("TEST-BADST", "GROWING", 10);
        send(KEY, INCIDENTS, items(inc("EXT-B", "TEST-BADST", "DONE", base)))
                .andExpect(jsonPath("$.saved").value(0))
                .andExpect(jsonPath("$.rejected.length()").value(1));
    }

    @Test
    void incident_acceptedForClosedBatch() throws Exception {
        createBatch("TEST-INCCL", "CLOSED", 42);
        send(KEY, INCIDENTS, items(inc("EXT-C", "TEST-INCCL", "OPEN", base)))
                .andExpect(jsonPath("$.saved").value(1));
    }
}