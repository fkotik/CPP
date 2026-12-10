package ru.cpp.backend.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpSession;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthApiTest extends AbstractApiTest {

    /** Один тест запускается 5 раз с разными логинами (аналог dataProvider в PHPUnit). */
    @ParameterizedTest
    @ValueSource(strings = {"tech", "vet", "otk", "boss", "admin"})
    void demoUsersCanLogIn(String login) throws Exception {
        tryLogin(login, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void wrongPassword_returns401() throws Exception {
        tryLogin("tech", "wrong-password").andExpect(status().isUnauthorized());
    }

    @Test
    void unknownLogin_returns401() throws Exception {
        tryLogin("nobody", PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void deactivatedUser_cannotLogIn() throws Exception {
        tryLogin("petrov", PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void me_withoutLogin_returns401() throws Exception {
        getAs(null, "/api/auth/me").andExpect(status().isUnauthorized());
    }

    @Test
    void me_afterLogin_returnsCurrentUser() throws Exception {
        MockHttpSession tech = login("tech");
        getAs(tech, "/api/auth/me")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("tech")));
    }

    @Test
    void logout_endsSession() throws Exception {
        MockHttpSession tech = login("tech");
        postAs(tech, "/api/auth/logout").andExpect(status().is2xxSuccessful());
        getAs(tech, "/api/auth/me").andExpect(status().isUnauthorized());
    }

    @Test
    void publicHelloEndpoint_worksWithoutLogin() throws Exception {
        getAs(null, "/api/hello").andExpect(status().isOk());
    }
}