package ru.cpp.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import ru.cpp.backend.security.ApiKeyFilter;

/**
 * Отдельная цепочка безопасности для СЦ. Spring Security позволяет иметь несколько цепочек:
 * для каждого запроса берётся ПЕРВАЯ, чей securityMatcher подошёл (порядок задаёт @Order).
 * Основная цепочка (сессии, роли пользователей) для /api/integration/** не применяется,
 * а для остальных URL не применяется эта.
 */
@Configuration
public class IntegrationSecurityConfig {

    @Bean
    @Order(1) // раньше основной цепочки (у неё @Order нет, то есть самый низкий приоритет)
    public SecurityFilterChain integrationFilterChain(
            HttpSecurity http,
            @Value("${app.integration.api-key:}") String apiKey) throws Exception {

        http
                .securityMatcher("/api/integration/**")     // эта цепочка видит только эти URL
                .csrf(csrf -> csrf.disable())                // нет браузера и cookie, CSRF не нужен
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.anyRequest().hasRole("INTEGRATION"))
                .exceptionHandling(e -> e
                        // нет или неверный ключ -> 401 в нашем JSON-формате
                        .authenticationEntryPoint((req, res, ex) -> {
                            res.setStatus(401);
                            res.setContentType("application/json;charset=UTF-8");
                            res.getWriter().write("{\"message\":\"Неверный или отсутствующий API-ключ\"}");
                        })
                        .accessDeniedHandler((req, res, ex) -> {
                            res.setStatus(403);
                            res.setContentType("application/json;charset=UTF-8");
                            res.getWriter().write("{\"message\":\"Недостаточно прав для этого действия\"}");
                        }))
                // наш фильтр должен отработать ДО проверки прав (AuthorizationFilter)
                .addFilterBefore(new ApiKeyFilter(apiKey), AuthorizationFilter.class);

        return http.build();
    }
}