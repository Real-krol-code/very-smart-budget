package org.example.auth.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.auth.application.AuthModule;
import org.example.auth.application.InvalidCredentialsException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final AuthModule authModule;

    public JwtAuthenticationFilter(AuthModule authModule) {
        this.authModule = authModule;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return "POST".equalsIgnoreCase(request.getMethod())
                && ("/v1/auth/login".equals(path) || "/v1/auth/register".equals(path));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (header != null && header.regionMatches(
                true,
                0,
                BEARER_PREFIX,
                0,
                BEARER_PREFIX.length()
        )) {
            String token = header.substring(BEARER_PREFIX.length()).trim();

            try {
                var actor = authModule.authenticate(token);

                var authentication = new UsernamePasswordAuthenticationToken(
                        actor,
                        null,
                        List.of()
                );

                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
            } catch (InvalidCredentialsException exception) {
                SecurityContextHolder.clearContext();
            } catch (DataAccessException exception) {
                SecurityContextHolder.clearContext();

                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                response.setCharacterEncoding("UTF-8");
                response.setContentType("application/json");
                response.getWriter().write("""
                        {"code":"SERVICE_UNAVAILABLE","message":"Сервис временно недоступен","details":[]}
                        """);

                return;
            }
        }

        filterChain.doFilter(request, response);
    }
}
