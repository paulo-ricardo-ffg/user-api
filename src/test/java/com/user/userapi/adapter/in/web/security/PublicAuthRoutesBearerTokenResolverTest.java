package com.user.userapi.adapter.in.web.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * T16 (R002-22 CA-02): o cabeçalho {@code Authorization} é ignorado só em {@code POST /auth/login} e
 * {@code POST /auth/refresh}; token na query string continua desligado.
 */
class PublicAuthRoutesBearerTokenResolverTest {

    private static final String TOKEN = "abc.def.ghi";

    private final PublicAuthRoutesBearerTokenResolver resolver = new PublicAuthRoutesBearerTokenResolver();

    private static MockHttpServletRequest request(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        return request;
    }

    @ParameterizedTest
    @ValueSource(strings = {"/auth/login", "/auth/refresh"})
    void ignoresHeaderOnPublicPostRoutes(String path) {
        assertThat(resolver.resolve(request("POST", path))).isNull();

        MockHttpServletRequest withContextPath = request("POST", "/api" + path);
        withContextPath.setContextPath("/api");
        assertThat(resolver.resolve(withContextPath)).isNull();
    }

    @Test
    void readsHeaderEverywhereElse() {
        assertThat(resolver.resolve(request("GET", "/auth/login"))).isEqualTo(TOKEN);
        assertThat(resolver.resolve(request("POST", "/auth/logout"))).isEqualTo(TOKEN);
        assertThat(resolver.resolve(request("POST", "/auth/change-password"))).isEqualTo(TOKEN);
        assertThat(resolver.resolve(request("GET", "/employees"))).isEqualTo(TOKEN);
        assertThat(resolver.resolve(request("POST", "/auth/login/extra"))).isEqualTo(TOKEN);
    }

    @Test
    void ignoresTokenInQueryString() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/employees");
        request.setQueryString("access_token=" + TOKEN);
        request.addParameter("access_token", TOKEN);

        assertThat(resolver.resolve(request)).isNull();
    }
}
