package ru.cpp.backend.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpSession;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BatchApiTest extends AbstractApiTest {

    // ---------- доступ ----------

    @Test
    void list_withoutLogin_returns401() throws Exception {
        getAs(null, "/api/batches").andExpect(status().isUnauthorized());
    }

    @Test
    void list_asAdmin_returns403_withRussianMessage() throws Exception {
        getAs(login("admin"), "/api/batches")
                .andExpect(status().isForbidden())
                // jsonPath читает тело как UTF-8, поэтому русский текст сравнивается корректно
                .andExpect(jsonPath("$.message").value("Недостаточно прав для этого действия"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"tech", "vet", "otk", "boss"})
    void list_allowedRoles_return200(String login) throws Exception {
        getAs(login(login), "/api/batches").andExpect(status().isOk());
    }

    @Test
    void meta_containsReferenceData() throws Exception {
        getAs(login("tech"), "/api/batches/meta")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ross 308")))
                .andExpect(content().string(containsString("GROWING")));
    }

    @Test
    void houses_returns200() throws Exception {
        getAs(login("tech"), "/api/houses").andExpect(status().isOk());
    }

    // ---------- поиск и карточка ----------

    @Test
    void search_findsByNumber_andSkipsOthers() throws Exception {
        createBatch("TEST-AAA", "GROWING", 5);
        createBatch("TEST-BBB", "GROWING", 5);

        getAs(login("tech"), "/api/batches?search=TEST-AAA")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("TEST-AAA")))
                .andExpect(content().string(not(containsString("TEST-BBB"))));
    }

    @Test
    void filterByStatus_returnsOnlyThatStatus() throws Exception {
        createBatch("TEST-GROW", "GROWING", 5);
        createBatch("TEST-PLAN", "PLANTING", 0);

        getAs(login("tech"), "/api/batches?status=PLANTING")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("TEST-PLAN")))
                .andExpect(content().string(not(containsString("TEST-GROW"))));
    }

    @Test
    void card_existingBatch_returns200() throws Exception {
        int id = createBatch("TEST-CARD", "GROWING", 10);
        getAs(login("boss"), "/api/batches/" + id)
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("TEST-CARD")));
    }

    @Test
    void card_unknownBatch_returns404() throws Exception {
        getAs(login("tech"), "/api/batches/999999").andExpect(status().isNotFound());
    }

    // ---------- перевод статуса ----------

    @Test
    void advance_technologistMovesPlantingToGrowing() throws Exception {
        int id = createBatch("TEST-ADV", "PLANTING", 0);

        postAs(login("tech"), "/api/batches/" + id + "/advance").andExpect(status().is2xxSuccessful());

        assertThat(statusOf(id)).isEqualTo("GROWING");
    }

    @Test
    void advance_technologistWalksUpToSlaughter_butCannotCloseBatch() throws Exception {
        int id = createBatch("TEST-WALK", "PLANTING", 0);
        MockHttpSession tech = login("tech");

        postAs(tech, "/api/batches/" + id + "/advance").andExpect(status().is2xxSuccessful()); // GROWING
        postAs(tech, "/api/batches/" + id + "/advance").andExpect(status().is2xxSuccessful()); // WEIGHING
        postAs(tech, "/api/batches/" + id + "/advance").andExpect(status().is2xxSuccessful()); // SLAUGHTER
        assertThat(statusOf(id)).isEqualTo("SLAUGHTER");

        // Из SLAUGHTER партию двигает только ОТК
        postAs(tech, "/api/batches/" + id + "/advance").andExpect(status().is4xxClientError());
        assertThat(statusOf(id)).isEqualTo("SLAUGHTER");
    }

    @Test
    void advance_vet_returns403_andStatusUnchanged() throws Exception {
        int id = createBatch("TEST-VET", "PLANTING", 0);

        postAs(login("vet"), "/api/batches/" + id + "/advance").andExpect(status().isForbidden());

        assertThat(statusOf(id)).isEqualTo("PLANTING");
    }

    @Test
    void advance_manager_returns403() throws Exception {
        int id = createBatch("TEST-BOSS", "PLANTING", 0);

        postAs(login("boss"), "/api/batches/" + id + "/advance").andExpect(status().isForbidden());

        assertThat(statusOf(id)).isEqualTo("PLANTING");
    }

    @Test
    void advance_qcCannotMoveFromPlanting() throws Exception {
        int id = createBatch("TEST-QC1", "PLANTING", 0);

        postAs(login("otk"), "/api/batches/" + id + "/advance").andExpect(status().is4xxClientError());

        assertThat(statusOf(id)).isEqualTo("PLANTING");
    }

    @Test
    void advance_qcCannotCloseWithoutSlaughterResult_returns409() throws Exception {
        int id = createBatch("TEST-QC2", "SLAUGHTER", 42);

        postAs(login("otk"), "/api/batches/" + id + "/advance").andExpect(status().isConflict());

        assertThat(statusOf(id)).isEqualTo("SLAUGHTER");
    }

    // ---------- предпросмотр взвешивания ----------

    @Test
    void weighingPreview_calculatesPlanAndDeviation() throws Exception {
        // Возраст 28 дней, Ross 308: норматив на 28-й день = 1590 г.
        // Факт 1670 г: отклонение 80 г, то есть 80*100/1590 = 5.03 %
        int id = createBatch("TEST-W28", "GROWING", 28);
        String url = "/api/batches/" + id + "/weighings/preview?weighingDate=" + LocalDate.now()
                + "&actualAvgWeight=1670";

        getAs(login("tech"), url)
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("1590")))
                .andExpect(content().string(containsString("5.03")));
    }

    @Test
    void weighingPreview_isForbiddenForVet() throws Exception {
        int id = createBatch("TEST-W28B", "GROWING", 28);
        String url = "/api/batches/" + id + "/weighings/preview?weighingDate=" + LocalDate.now()
                + "&actualAvgWeight=1670";

        getAs(login("vet"), url).andExpect(status().isForbidden());
    }
}