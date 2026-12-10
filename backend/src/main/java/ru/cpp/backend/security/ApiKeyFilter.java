package ru.cpp.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * Проверяет заголовок X-API-Key. Аналог middleware в Laravel.
 * Если ключ верный, запрос "аутентифицируется" ролью INTEGRATION.
 * Если неверный или отсутствует, фильтр ничего не делает, и дальше Spring Security
 * сам вернёт 401 (см. IntegrationSecurityConfig).
 *
 * ВАЖНО: это НЕ @Component, иначе Spring Boot сам добавит фильтр во ВСЕ запросы
 * (тот же урок, что с ActiveUserFilter). Мы создаём его вручную в IntegrationSecurityConfig.
 */
public class ApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-API-Key";

    private final byte[] expectedKey;

    public ApiKeyFilter(String apiKey) {
        // Пустой ключ в настройках = интеграция закрыта для всех ("fail closed").
        this.expectedKey = apiKey == null ? new byte[0] : apiKey.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String given = request.getHeader(HEADER);

        // MessageDigest.isEqual сравнивает за постоянное время (не останавливается на первом
        // несовпавшем байте), поэтому ключ нельзя подобрать, замеряя время ответа.
        // Обычный equals так не умеет.
        if (expectedKey.length > 0 && given != null
                && MessageDigest.isEqual(expectedKey, given.getBytes(StandardCharsets.UTF_8))) {
            var auth = new UsernamePasswordAuthenticationToken(
                    "situation-center", null,
                    List.of(new SimpleGrantedAuthority("ROLE_INTEGRATION")));
            SecurityContextHolder.getContext().setAuthentication(auth);
        }
        chain.doFilter(request, response); // передаём дальше в любом случае
    }
}