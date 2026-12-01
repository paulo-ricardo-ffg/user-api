package com.user.userapi.adapter.in.web.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * 401 em Problem Details para qualquer falha de autenticação da cadeia: sem token, token inválido, expirado, de
 * sessão revogada ou de conta inativa (R002-22 CA-01, R002-07 CA-03 a CA-05, R002-14, R002-15 CA-05).
 *
 * <p>O cabeçalho é sempre {@code WWW-Authenticate: Bearer}, sem {@code error_description}, e o corpo só leva textos
 * fixos: a mensagem da exceção (que pode vir da biblioteca de JWT) nunca é usada (R002-24 CA-01).
 *
 * <p>Exceção: {@link AuthenticationServiceException} (falha de infraestrutura ao autenticar, por exemplo, banco fora)
 * não é falha de credencial. Vira 500 com o mesmo texto genérico do {@code ApiExceptionHandler} e sem
 * {@code WWW-Authenticate}, para o cliente não refazer o login à toa (design 002, "Falha de infraestrutura"). O log
 * registra só a classe da causa e a URI: nunca o token, a query string nem a mensagem da exceção.
 */
public final class ProblemDetailAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private static final Logger LOG = LoggerFactory.getLogger(ProblemDetailAuthenticationEntryPoint.class);

    static final String TITLE = "Não autenticado";
    static final String DETAIL = "Autenticação ausente, inválida ou expirada.";
    /** Os mesmos textos do 500 genérico do {@code ApiExceptionHandler}. */
    static final String INTERNAL_ERROR_TITLE = "Erro interno";
    static final String INTERNAL_ERROR_DETAIL = "Erro interno. Tente novamente mais tarde.";

    private final ObjectMapper objectMapper;

    public ProblemDetailAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        if (authException instanceof AuthenticationServiceException) {
            Throwable cause = authException.getCause() != null ? authException.getCause() : authException;
            LOG.error("Falha de infraestrutura durante a autenticação em {}: {}", request.getRequestURI(),
                cause.getClass().getName());
            ProblemResponses.write(objectMapper, request, response, HttpStatus.INTERNAL_SERVER_ERROR.value(),
                INTERNAL_ERROR_TITLE, INTERNAL_ERROR_DETAIL);
            return;
        }
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        ProblemResponses.write(objectMapper, request, response, HttpStatus.UNAUTHORIZED.value(), TITLE, DETAIL);
    }
}
