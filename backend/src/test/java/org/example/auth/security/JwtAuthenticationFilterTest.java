package org.example.auth.security;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import jakarta.servlet.FilterChain;
import org.example.auth.application.AuthModule;
import org.example.auth.application.InvalidCredentialsException;
import org.example.auth.domain.Actor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Epic("Аутентификация")
@Feature("Проверка JWT-фильтра")
class JwtAuthenticationFilterTest {

    private AuthModule authModule;
    private JwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        authModule = mock(AuthModule.class);
        filter = new JwtAuthenticationFilter(authModule);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @Story("Проверка JWT-фильтра")
    @DisplayName("Фильтр пропускает POST входа и регистрации")
    @Severity(SeverityLevel.NORMAL)
    void skipsLoginAndRegistrationOnlyForPost() {
        MockHttpServletRequest login = new MockHttpServletRequest("POST", "/v1/auth/login");
        login.setServletPath("/v1/auth/login");
        MockHttpServletRequest loginGet = new MockHttpServletRequest("GET", "/v1/auth/login");
        loginGet.setServletPath("/v1/auth/login");
        MockHttpServletRequest otherPost = new MockHttpServletRequest("POST", "/v1/auth/me");
        otherPost.setServletPath("/v1/auth/me");
        MockHttpServletRequest register = new MockHttpServletRequest("POST", "/v1/auth/register");
        register.setServletPath("/v1/auth/register");
        MockHttpServletRequest registerGet = new MockHttpServletRequest("GET", "/v1/auth/register");
        registerGet.setServletPath("/v1/auth/register");

        assertTrue(filter.shouldNotFilter(register));
        assertFalse(filter.shouldNotFilter(registerGet));
        assertTrue(filter.shouldNotFilter(login));
        assertFalse(filter.shouldNotFilter(loginGet));
        assertFalse(filter.shouldNotFilter(otherPost));
    }

    @Test
    @Story("Проверка JWT-фильтра")
    @DisplayName("Запрос без Authorization проходит без аутентификации")
    @Severity(SeverityLevel.NORMAL)
    void continuesRequestWithoutAuthorizationHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/goals");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verifyNoInteractions(authModule);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    @Story("Проверка JWT-фильтра")
    @DisplayName("Заголовок не с Bearer не запускает проверку токена")
    @Severity(SeverityLevel.NORMAL)
    void ignoresNonBearerAuthorizationHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/goals");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verifyNoInteractions(authModule);
    }

    @Test
    @Story("Проверка JWT-фильтра")
    @DisplayName("Валидный Bearer-токен устанавливает Actor в SecurityContext")
    @Severity(SeverityLevel.CRITICAL)
    void authenticatesBearerTokenAndContinuesChain() throws Exception {
        UUID userId = UUID.randomUUID();
        Actor actor = new Actor(userId);
        when(authModule.authenticate("valid-token")).thenReturn(actor);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/goals");
        request.addHeader(HttpHeaders.AUTHORIZATION, "bearer valid-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertEquals(actor, authentication.getPrincipal());
        assertTrue(authentication.isAuthenticated());
        verify(chain).doFilter(request, response);
    }

    @Test
    @Story("Проверка JWT-фильтра")
    @DisplayName("Недействительный токен очищает контекст, но запрос продолжает выполнение")
    @Severity(SeverityLevel.NORMAL)
    void invalidTokenClearsContextAndContinuesChain() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        new Actor(UUID.randomUUID()), null, java.util.List.of()));
        when(authModule.authenticate("bad-token"))
                .thenThrow(new InvalidCredentialsException());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/goals");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer bad-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(chain).doFilter(request, response);
    }

    @Test
    @Story("Проверка JWT-фильтра")
    @DisplayName("Ошибка базы данных при проверке токена возвращает 503 и не продолжает цепочку фильтров")
    @Severity(SeverityLevel.NORMAL)
    void databaseFailureReturnsServiceUnavailable() throws Exception {
        when(authModule.authenticate("token"))
                .thenThrow(new DataAccessResourceFailureException("database down"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/goals");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertEquals(503, response.getStatus());
        assertEquals("UTF-8", response.getCharacterEncoding());
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_JSON_VALUE));
        assertTrue(response.getContentAsString().contains("\"code\":\"SERVICE_UNAVAILABLE\""));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(chain, never()).doFilter(request, response);
    }
}
