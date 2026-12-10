package ru.cpp.backend.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.cpp.backend.api.ApiAsserts.assertNum;
import static ru.cpp.backend.api.ApiAsserts.statusIn;

/** Сводный отчёт за период по closed_at: только Руководитель. */
class ReportApiTest extends AbstractApiTest {

    private final LocalDate today = LocalDate.now();

    /** Период с запасом в сутки в обе стороны: не зависим от часового пояса БД и полуночи. */
    private String period() {
        return "from=" + today.minusDays(1) + "&to=" + today.plusDays(1);
    }

    /**
     * Доводит партию до CLOSED через API, как в жизни: ОТК вводит убой, затем переводит в "Закрыта".
     * withFeed - добавить показатели корма (FEED_CONSUMPTION) на 77414,4 кг.
     */
    private int closedBatch(String number, boolean withFeed) throws Exception {
        int id = createBatch(number, "SLAUGHTER", 42);
        var otk = login("otk");

        postJson(otk, "/api/batches/" + id + "/slaughter-result",
                "{\"slaughterDate\":\"" + today + "\",\"actualCount\":19200,"
                        + "\"finalLiveWeight\":48384.00,\"productOutputWeight\":36288.00,"
                        + "\"qualityResult\":\"COMPLIANT\"}")
                .andExpect(status().isCreated());
        postAs(otk, "/api/batches/" + id + "/advance").andExpect(status().is2xxSuccessful());
        assertThat(statusOf(id)).isEqualTo("CLOSED");

        if (withFeed) {
            for (String kg : new String[]{"40000", "37414.4"}) {
                jdbc.update("""
                        INSERT INTO indicator (batch_id, indicator_type, value, unit, measured_at, source_system)
                        VALUES (?, 'FEED_CONSUMPTION', ?, 'kg', now() - interval '10 days', 'SITUATION_CENTER')
                        """, id, new BigDecimal(kg));
            }
        }
        return id;
    }

    // ---------- содержимое отчёта ----------

    @Test
    void closedBatch_appearsInReport_withCorrectNumbers() throws Exception {
        closedBatch("AT-R-001", true);

        MvcResult r = getAs(login("boss"), "/api/reports/summary?" + period())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batchCount").value(1))
                .andExpect(jsonPath("$.rows.length()").value(1))
                .andExpect(jsonPath("$.rows[0].batchNumber").value("AT-R-001"))
                .andExpect(jsonPath("$.rows[0].ageDays").value(42))
                .andExpect(jsonPath("$.rows[0].initialCount").value(20000))
                .andExpect(jsonPath("$.rows[0].actualCount").value(19200))
                .andReturn();

        assertNum(r, "$.rows[0].survivalPercent", "96");
        assertNum(r, "$.rows[0].avgDailyGainG", "59");
        assertNum(r, "$.rows[0].fcr", "1.6");
        assertNum(r, "$.rows[0].productYieldPercent", "75");
        // Карточки сверху: для одной партии средние равны её значениям
        assertNum(r, "$.avgSurvivalPercent", "96");
        assertNum(r, "$.avgDailyGainG", "59");
        assertNum(r, "$.avgFcr", "1.6");
        assertNum(r, "$.avgYieldPercent", "75");
    }

    @Test
    void noFeedData_fcrIsNull_withExplanation() throws Exception {
        closedBatch("AT-R-002", false);

        getAs(login("boss"), "/api/reports/summary?" + period())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].fcr").value(nullValue()))
                .andExpect(jsonPath("$.rows[0].fcrNote").isNotEmpty())
                .andExpect(jsonPath("$.avgFcr").value(nullValue()));
    }

    @Test
    void batchNotClosed_isNotInReport() throws Exception {
        createBatch("AT-R-003", "SLAUGHTER", 42);   // убой есть/нет - не важно, партия не закрыта

        getAs(login("boss"), "/api/reports/summary?" + period())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batchCount").value(0))
                .andExpect(jsonPath("$.rows.length()").value(0));
    }

    @Test
    void periodInThePast_isEmpty_andAveragesAreNull() throws Exception {
        closedBatch("AT-R-004", true);   // закрыта сегодня, в прошлом периоде её быть не должно

        getAs(login("boss"), "/api/reports/summary?from=" + today.minusDays(30) + "&to=" + today.minusDays(10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batchCount").value(0))
                .andExpect(jsonPath("$.avgSurvivalPercent").value(nullValue()))
                .andExpect(jsonPath("$.avgDailyGainG").value(nullValue()))
                .andExpect(jsonPath("$.avgFcr").value(nullValue()))
                .andExpect(jsonPath("$.avgYieldPercent").value(nullValue()));
    }

    // ---------- параметры ----------

    @Test
    void fromAfterTo_isRejected() throws Exception {
        getAs(login("boss"), "/api/reports/summary?from=" + today + "&to=" + today.minusDays(5))
                .andExpect(statusIn(400, 409, 422));
    }

    @Test
    void missingOrBadParams_areClientErrors() throws Exception {
        getAs(login("boss"), "/api/reports/summary?from=" + today).andExpect(statusIn(400, 422));
        getAs(login("boss"), "/api/reports/summary?from=abc&to=" + today).andExpect(statusIn(400, 422));
    }

    // ---------- CSV ----------

    @Test
    void export_returnsCsvFile_withBom_andRow() throws Exception {
        closedBatch("AT-R-005", true);

        MvcResult r = getAs(login("boss"), "/api/reports/summary/export?" + period())
                .andExpect(status().isOk())
                .andReturn();

        String contentType = r.getResponse().getContentType();
        String disposition = r.getResponse().getHeader("Content-Disposition");
        assertThat(contentType).startsWith("text/csv");
        assertThat(disposition).contains("attachment").contains(".csv");

        // Тело читаем как байты: первые 3 байта UTF-8 BOM (EF BB BF), иначе Excel покажет кракозябры
        byte[] bytes = r.getResponse().getContentAsByteArray();
        assertThat(bytes[0] & 0xFF).isEqualTo(0xEF);
        assertThat(bytes[1] & 0xFF).isEqualTo(0xBB);
        assertThat(bytes[2] & 0xFF).isEqualTo(0xBF);

        String csv = new String(bytes, StandardCharsets.UTF_8);
        String[] lines = csv.strip().split("\\R");
        assertThat(lines.length).as("заголовок + одна строка данных").isGreaterThanOrEqualTo(2);
        assertThat(lines[0]).contains(";");                      // разделитель - точка с запятой
        assertThat(csv).contains("AT-R-005");
    }

    // ---------- права ----------

    @ParameterizedTest
    @ValueSource(strings = {"tech", "vet", "otk", "admin"})
    void otherRoles_cannotSeeReport_403(String login) throws Exception {
        getAs(login(login), "/api/reports/summary?" + period()).andExpect(status().isForbidden());
        getAs(login(login), "/api/reports/summary/export?" + period()).andExpect(status().isForbidden());
    }

    @Test
    void anonymous_401() throws Exception {
        getAs(null, "/api/reports/summary?" + period()).andExpect(status().isUnauthorized());
        getAs(null, "/api/reports/summary/export?" + period()).andExpect(status().isUnauthorized());
    }
}