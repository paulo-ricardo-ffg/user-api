package com.user.userapi.adapter.in.web.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * 403 em Problem Details para usuário autenticado sem a autoridade {@code PASSWORD_OK}, isto é, com troca de senha
 * obrigatória (R002-19 CA-01). Nesta spec é a única negação feita pela cadeia; a spec 003 revisa o texto se surgirem
 * outras. A mensagem da exceção nunca é usada.
 */
public final class ProblemDetailAccessDeniedHandler implements AccessDeniedHandler {

    static final String TITLE = "Acesso negado";
    static final String DETAIL = "A troca de senha é obrigatória. Use POST /auth/change-password ou faça logout.";

    private final ObjectMapper objectMapper;

    public ProblemDetailAccessDeniedHandler(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        ProblemResponses.write(objectMapper, request, response, HttpStatus.FORBIDDEN.value(), TITLE, DETAIL);
    }
}
