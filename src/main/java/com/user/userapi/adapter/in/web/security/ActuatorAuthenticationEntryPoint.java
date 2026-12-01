package com.user.userapi.adapter.in.web.security;

import static com.user.userapi.adapter.in.web.ApiExceptionHandler.INTERNAL_ERROR_DETAIL;
import static com.user.userapi.adapter.in.web.ApiExceptionHandler.INTERNAL_ERROR_TITLE;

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
 * 401 em Problem Details da cadeia do Actuator (spec 006, R006-03; Dúvida 11 = A).
 *
 * <p>Qualquer rota protegida de {@code /actuator/**} sem credencial técnica válida recebe a mesma resposta, com
 * {@code WWW-Authenticate: Basic realm="actuator"} e textos fixos: a mensagem da exceção nunca é usada. Assim a
 * resposta não revela se o endpoint existe, nem se o usuário existe ou a senha está errada.
 *
 * <p>Exceção: {@link AuthenticationServiceException} (falha de infraestrutura ao autenticar) vira 500 com os mesmos
 * textos do 500 genérico e sem {@code WWW-Authenticate}, como no {@link ProblemDetailAuthenticationEntryPoint}. O log
 * de ERROR registra a URI (sem query string) e a causa com a pilha, mesma regra do
 * {@link ProblemDetailAuthenticationEntryPoint} (design 006, linha do entry point; decisão do usuário em 01/12/2026);
 * nunca o cabeçalho {@code Authorization}.
 */
public final class ActuatorAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private static final Logger LOG = LoggerFactory.getLogger(ActuatorAuthenticationEntryPoint.class);

    static final String CHALLENGE = "Basic realm=\"actuator\"";
    static final String TITLE = "Não autenticado";
    static final String DETAIL = "Credencial ausente ou inválida.";

    private final ObjectMapper objectMapper;

    public ActuatorAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        if (authException instanceof AuthenticationServiceException) {
            Throwable cause = authException.getCause() != null ? authException.getCause() : authException;
            LOG.error("Falha de infraestrutura durante a autenticação em {}", request.getRequestURI(), cause);
            ProblemResponses.write(objectMapper, request, response, HttpStatus.INTERNAL_SERVER_ERROR.value(),
                INTERNAL_ERROR_TITLE, INTERNAL_ERROR_DETAIL);
            return;
        }
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE);
        ProblemResponses.write(objectMapper, request, response, HttpStatus.UNAUTHORIZED.value(), TITLE, DETAIL);
    }
}
