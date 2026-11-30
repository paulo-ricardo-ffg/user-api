package com.user.userapi.adapter.in.web.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * 401 em Problem Details para qualquer falha de autenticação da cadeia: sem token, token inválido, expirado, de
 * sessão revogada ou de conta inativa (R002-22 CA-01, R002-07 CA-03 a CA-05, R002-14, R002-15 CA-05).
 *
 * <p>O cabeçalho é sempre {@code WWW-Authenticate: Bearer}, sem {@code error_description}, e o corpo só leva textos
 * fixos: a mensagem da exceção (que pode vir da biblioteca de JWT) nunca é usada (R002-24 CA-01).
 */
public final class ProblemDetailAuthenticationEntryPoint implements AuthenticationEntryPoint {

    static final String TITLE = "Não autenticado";
    static final String DETAIL = "Autenticação ausente, inválida ou expirada.";

    private final ObjectMapper objectMapper;

    public ProblemDetailAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        ProblemResponses.write(objectMapper, request, response, HttpStatus.UNAUTHORIZED.value(), TITLE, DETAIL);
    }
}
