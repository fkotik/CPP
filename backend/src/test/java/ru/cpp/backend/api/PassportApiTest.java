package ru.cpp.backend.api;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PassportApiTest extends AbstractApiTest {

    private final OffsetDateTime base =
            OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS).minusHours(5);

    private static String iso(OffsetDateTime t) {
        return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(t);
    }

    /** Кладёт в партию 2 показателя (-5 ч и -4 ч) и 1 инцидент (-3 ч, он самый новый). */
    private int batchWithThreeEvents() throws Exception {
        int id = createBatch("TEST-PASS", "GROWING", 10);

        String indicators = """
                {"items":[
                 {"batchNumber":"TEST-PASS","indicatorType":"TEMPERATURE","value":22,"unit":"C","measuredAt":"%s"},
                 {"batchNumber":"TEST-PASS","indicatorType":"TEMPERATURE","value":23,"unit":"C","measuredAt":"%s"}]}"""
                .formatted(iso(base), iso(base.plusHours(1)));
        String incident = """
                {"items":[{"externalId":"EXT-P","batchNumber":"TEST-PASS","incidentType":"TEMPERATURE_HIGH",
                 "description":"Too hot","status":"OPEN","occurredAt":"%s"}]}""".formatted(iso(base.plusHours(2)));

        for (String[] call : new String[][]{
                {"/api/integration/indicators", indicators},
                {"/api/integration/incidents", incident}}) {
            mvc.perform(MockMvcRequestBuilders.post(call[0])
                            .header("X-API-Key", "test-key")
                            .contentType(APPLICATION_JSON).characterEncoding("UTF-8").content(call[1]))
                    .andExpect(status().isOk());
        }
        return id;
    }

    @Test
    void events_returnsAllEvents_newestFirst() throws Exception {
        int id = batchWithThreeEvents();

        getAs(login("tech"), "/api/batches/" + id + "/events")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].kind").value("INCIDENT"))   // самый новый сверху
                .andExpect(jsonPath("$.items[2].kind").value("INDICATOR")); // самый старый снизу
    }

    @Test
    void events_filterByKind() throws Exception {
        int id = batchWithThreeEvents();

        getAs(login("tech"), "/api/batches/" + id + "/events?kind=INDICATOR")
                .andExpect(jsonPath("$.total").value(2));
        getAs(login("tech"), "/api/batches/" + id + "/events?kind=INCIDENT")
                .andExpect(jsonPath("$.total").value(1));
        getAs(login("tech"), "/api/batches/" + id + "/events?kind=VET")
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void events_pagination() throws Exception {
        int id = batchWithThreeEvents();

        getAs(login("tech"), "/api/batches/" + id + "/events?page=0&size=2")
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.total").value(3));
        getAs(login("tech"), "/api/batches/" + id + "/events?page=1&size=2")
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void events_unknownKind_returns400() throws Exception {
        int id = createBatch("TEST-KIND", "GROWING", 10);
        getAs(login("tech"), "/api/batches/" + id + "/events?kind=ABC").andExpect(status().isBadRequest());
    }

    @Test
    void events_readableByAllViewRoles_butNotAdmin() throws Exception {
        int id = createBatch("TEST-ROLES", "GROWING", 10);
        for (String user : new String[]{"tech", "vet", "otk", "boss"}) {
            getAs(login(user), "/api/batches/" + id + "/events").andExpect(status().isOk());
        }
        getAs(login("admin"), "/api/batches/" + id + "/events").andExpect(status().isForbidden());
    }

    @Test
    void summary_beforeSlaughter_survivalIsNull() throws Exception {
        int id = createBatch("TEST-SUM", "GROWING", 10);

        getAs(login("tech"), "/api/batches/" + id + "/summary")
                .andExpect(status().isOk())
                // doesNotExist() срабатывает и когда поля нет, и когда оно равно null
                .andExpect(jsonPath("$.survivalPercent").doesNotExist());
    }
}