package ru.cpp.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Аналог middleware: на КАЖДОМ запросе сверяет пользователя из сессии с БД.
 *  - деактивирован или удалён -> сессия уничтожается, дальше он "аноним" -> 401;
 *  - жив -> права (роль) берутся из БД заново, поэтому смена роли действует сразу.
 *
 * ВАЖНО: класс НЕ помечен @Component. Иначе Spring Boot сам зарегистрирует его как
 * servlet-фильтр ещё раз, и он выполнялся бы дважды. Мы создаём его вручную в SecurityConfig.
 */
public class ActiveUserFilter extends OncePerRequestFilter {

    private final UserDetailsService userDetailsService;

    public ActiveUserFilter(UserDetailsService userDetailsService) {
        this.userDetailsService = userDetailsService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {

        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        boolean loggedIn = current != null
                && current.isAuthenticated()
                && !(current instanceof AnonymousAuthenticationToken);

        if (loggedIn) {
            UserDetails fresh = load(current.getName());
            if (fresh == null || !fresh.isEnabled()) {
                // Пользователь больше не имеет права входить: выбрасываем сессию
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);   // false = не создавать новую
                if (session != null) {
                    session.invalidate();
                }
            } else {
                // Подменяем Authentication свежим: актуальные роли из БД
                SecurityContextHolder.getContext().setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(
                                fresh, null, fresh.getAuthorities()));
            }
        }
        chain.doFilter(request, response);   // передаём запрос дальше по цепочке (как $next($request))
    }

    private UserDetails load(String login) {
        try {
            return userDetailsService.loadUserByUsername(login);
        } catch (UsernameNotFoundException e) {
            return null;
        }
    }
}