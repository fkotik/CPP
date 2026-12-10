package ru.cpp.backend.api;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserAdminApiTest extends AbstractApiTest {

    private static final String NEW_PASSWORD = "Passw0rd!x";
    /** Логины с префиксом autotest удаляются в cleanDatabase() перед каждым тестом. */
    private static final String NEW_LOGIN = "autotest01";

    private int roleId(String code) {
        return queryInt("SELECT role_id FROM role WHERE code = ?", code);
    }

    private int userId(String login) {
        return queryInt("SELECT user_id FROM app_user WHERE login = ?", login);
    }

    private String userJson(String login, String roleCode, String password) {
        return """
                {"surname":"Testov","name":"Test","login":"%s","roleId":%d,"password":"%s"}"""
                .formatted(login, roleId(roleCode), password);
    }

    // ---------- доступ ----------

    @Test
    void list_nonAdminRoles_return403() throws Exception {
        for (String user : new String[]{"tech", "vet", "otk", "boss"}) {
            getAs(login(user), "/api/users").andExpect(status().isForbidden());
        }
    }

    @Test
    void list_withoutLogin_returns401() throws Exception {
        getAs(null, "/api/users").andExpect(status().isUnauthorized());
    }

    @Test
    void list_asAdmin_returns200() throws Exception {
        MockHttpSession admin = login("admin");
        getAs(admin, "/api/users").andExpect(status().isOk());
        getAs(admin, "/api/users/roles").andExpect(status().isOk());
    }

    // ---------- создание ----------

    @Test
    void create_thenNewUserCanLogIn() throws Exception {
        MockHttpSession admin = login("admin");

        postJson(admin, "/api/users", userJson(NEW_LOGIN, "VET", NEW_PASSWORD))
                .andExpect(status().is2xxSuccessful());

        tryLogin(NEW_LOGIN, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void create_duplicateLogin_returns409() throws Exception {
        MockHttpSession admin = login("admin");
        postJson(admin, "/api/users", userJson("tech", "VET", NEW_PASSWORD)).andExpect(status().isConflict());
    }

    @Test
    void create_invalidLogin_returns422() throws Exception {
        MockHttpSession admin = login("admin");
        postJson(admin, "/api/users", userJson("Bad Login!", "VET", NEW_PASSWORD))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.fieldErrors").exists());
    }

    @Test
    void create_shortPassword_returns422() throws Exception {
        MockHttpSession admin = login("admin");
        postJson(admin, "/api/users", userJson(NEW_LOGIN, "VET", "short"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void create_byTechnologist_returns403() throws Exception {
        postJson(login("tech"), "/api/users", userJson(NEW_LOGIN, "VET", NEW_PASSWORD))
                .andExpect(status().isForbidden());
    }

    // ---------- деактивация ----------

    @Test
    void deactivate_takesEffectImmediately_andCanBeUndone() throws Exception {
        MockHttpSession admin = login("admin");
        postJson(admin, "/api/users", userJson(NEW_LOGIN, "VET", NEW_PASSWORD))
                .andExpect(status().is2xxSuccessful());

        // Пользователь вошёл и работает
        MockHttpSession vet = loginWith(NEW_LOGIN, NEW_PASSWORD);
        getAs(vet, "/api/batches").andExpect(status().isOk());

        // Админ деактивирует. Уже открытая сессия перестаёт работать СРАЗУ (работа ActiveUserFilter)
        postAs(admin, "/api/users/" + userId(NEW_LOGIN) + "/deactivate").andExpect(status().is2xxSuccessful());
        getAs(vet, "/api/batches").andExpect(status().isUnauthorized());
        tryLogin(NEW_LOGIN, NEW_PASSWORD).andExpect(status().isUnauthorized());

        // Активация возвращает возможность входа
        postAs(admin, "/api/users/" + userId(NEW_LOGIN) + "/activate").andExpect(status().is2xxSuccessful());
        tryLogin(NEW_LOGIN, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    void admin_cannotDeactivateThemselves_returns409() throws Exception {
        MockHttpSession admin = login("admin");
        postAs(admin, "/api/users/" + userId("admin") + "/deactivate").andExpect(status().isConflict());
    }

    @Test
    void delete_isNotAllowed_returns405() throws Exception {
        MockHttpSession admin = login("admin");
        deleteAs(admin, "/api/users/" + userId("tech")).andExpect(status().isMethodNotAllowed());
    }
}