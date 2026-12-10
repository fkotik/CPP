package ru.cpp.backend.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ru.cpp.backend.api.ApiAsserts.statusIn;

/** PATCH /api/users/{id}/role: смена роли (только Администратор). */
class UserRoleChangeApiTest extends AbstractApiTest {

    /** Пользователь, созданный напрямую в БД. Удаляется в cleanDatabase() (логин начинается с autotest). */
    private int createAutotestUser(String roleCode) {
        return jdbc.queryForObject("""
                INSERT INTO app_user (surname, name, patronymic, login, password_hash, role_id, is_active, created_at)
                VALUES ('Тестов', 'Тест', 'Тестович', 'autotest_role', 'x',
                        (SELECT role_id FROM role WHERE code = ?), true, now())
                RETURNING user_id
                """, Integer.class, roleCode);
    }

    private int roleId(String code) {
        return queryInt("SELECT role_id FROM role WHERE code = ?", code);
    }

    private String roleCodeOf(int userId) {
        return jdbc.queryForObject("""
                SELECT r.code FROM app_user u JOIN role r ON r.role_id = u.role_id WHERE u.user_id = ?
                """, String.class, userId);
    }

    /** В AbstractApiTest нет patch-хелпера, поэтому отправляем запрос напрямую через mvc. */
    private ResultActions patchRole(MockHttpSession session, int userId, String json) throws Exception {
        var b = MockMvcRequestBuilders.patch("/api/users/" + userId + "/role")
                .contentType(APPLICATION_JSON).characterEncoding("UTF-8").content(json);
        if (session != null) {
            b.session(session);
        }
        return mvc.perform(b);
    }

    @Test
    void admin_changesRole() throws Exception {
        int userId = createAutotestUser("TECHNOLOGIST");

        patchRole(login("admin"), userId, "{\"roleId\":" + roleId("VET") + "}")
                .andExpect(status().is2xxSuccessful());

        assertThat(roleCodeOf(userId)).isEqualTo("VET");
    }

    @ParameterizedTest
    @ValueSource(strings = {"tech", "vet", "otk", "boss"})
    void otherRoles_cannotChangeRole_403(String login) throws Exception {
        int userId = createAutotestUser("TECHNOLOGIST");

        patchRole(login(login), userId, "{\"roleId\":" + roleId("VET") + "}")
                .andExpect(status().isForbidden());

        assertThat(roleCodeOf(userId)).isEqualTo("TECHNOLOGIST");
    }

    @Test
    void anonymous_401() throws Exception {
        int userId = createAutotestUser("TECHNOLOGIST");
        patchRole(null, userId, "{\"roleId\":" + roleId("VET") + "}").andExpect(status().isUnauthorized());
    }

    @Test
    void missingRoleId_returns422() throws Exception {
        int userId = createAutotestUser("TECHNOLOGIST");

        patchRole(login("admin"), userId, "{}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.fieldErrors").exists());
        assertThat(roleCodeOf(userId)).isEqualTo("TECHNOLOGIST");
    }

    @Test
    void unknownRole_isRejected_andRoleUnchanged() throws Exception {
        int userId = createAutotestUser("TECHNOLOGIST");

        patchRole(login("admin"), userId, "{\"roleId\":999999}").andExpect(statusIn(404, 409, 422));

        assertThat(roleCodeOf(userId)).isEqualTo("TECHNOLOGIST");
    }

    @Test
    void unknownUser_returns404() throws Exception {
        patchRole(login("admin"), 999999, "{\"roleId\":" + roleId("VET") + "}")
                .andExpect(status().isNotFound());
    }
}