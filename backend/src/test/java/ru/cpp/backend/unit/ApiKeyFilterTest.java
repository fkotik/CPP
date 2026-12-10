package ru.cpp.backend.unit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import ru.cpp.backend.security.ApiKeyFilter;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyFilterTest {

    /** SecurityContextHolder хранит данные в потоке: чистим, чтобы тесты не влияли друг на друга. */
    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    /** Прогоняет запрос через фильтр; headerValue == null значит "заголовка нет". */
    private MockFilterChain run(ApiKeyFilter filter, String headerValue) throws Exception {
        var request = new MockHttpServletRequest();
        if (headerValue != null) {
            request.addHeader("X-API-Key", headerValue);
        }
        var chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return chain;
    }

    @Test
    void correctKey_authenticatesWithIntegrationRole() throws Exception {
        run(new ApiKeyFilter("secret"), "secret");

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        List<String> roles = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
        assertThat(roles).containsExactly("ROLE_INTEGRATION");
    }

    @Test
    void wrongKey_doesNotAuthenticate_butRequestContinues() throws Exception {
        MockFilterChain chain = run(new ApiKeyFilter("secret"), "other");

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        // Фильтр сам не отвечает 401: он передаёт запрос дальше, а 401 даёт Spring Security
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void missingHeader_doesNotAuthenticate() throws Exception {
        run(new ApiKeyFilter("secret"), null);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void emptyConfiguredKey_failsClosed() throws Exception {
        // Ключ в настройках пустой, а клиент прислал пустой заголовок: пускать нельзя
        run(new ApiKeyFilter(""), "");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}