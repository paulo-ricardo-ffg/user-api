package com.user.userapi.adapter.in.web.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/**
 * Entry point da cadeia de segurança: falha de credencial vira 401 (R002-22 CA-01, R002-24 CA-01); falha de
 * infraestrutura durante a autenticação vira 500 genérico (design 002, "Falha de infraestrutura"; revisão de
 * segurança S2/B1).
 *
 * <p>Os textos esperados vêm do design (o 500 é o mesmo do {@code ApiExceptionHandler}), não do código.
 */
@ExtendWith(OutputCaptureExtension.class)
class ProblemDetailAuthenticationEntryPointTest {

    private static final String INTERNAL_ERROR_TITLE = "Erro interno";
    private static final String INTERNAL_ERROR_DETAIL = "Erro interno. Tente novamente mais tarde.";
    /** Valores fictícios que nunca podem aparecer na resposta nem no log. */
    private static final String TOKEN = "eyJhbGciOiJSUzI1NiJ9.token-ficticio.assinatura";
    private static final String CAUSE_MESSAGE = "mensagem ficticia da causa de infraestrutura";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ProblemDetailAuthenticationEntryPoint entryPoint = new ProblemDetailAuthenticationEntryPoint(objectMapper);

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/employees/123456789");
        request.setQueryString("name=consulta-ficticia");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        return request;
    }

    // Banco fora ao carregar o usuário: 500 em Problem Details genérico, sem WWW-Authenticate e sem a causa
    @Test
    void authenticationServiceExceptionReturns500Problem(CapturedOutput output) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthenticationServiceException failure = new AuthenticationServiceException("Falha interna",
            new DataAccessResourceFailureException(CAUSE_MESSAGE));

        entryPoint.commence(request(), response, failure);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isNull();
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        JsonNode problem = objectMapper.readTree(body);
        assertThat(problem.path("type").asText()).isEqualTo("about:blank");
        assertThat(problem.path("title").asText()).isEqualTo(INTERNAL_ERROR_TITLE);
        assertThat(problem.path("status").asInt()).isEqualTo(500);
        assertThat(problem.path("detail").asText()).isEqualTo(INTERNAL_ERROR_DETAIL);
        assertThat(problem.path("instance").asText()).isEqualTo("/employees/123456789");
        assertThat(body).doesNotContain(CAUSE_MESSAGE, "DataAccess", "Falha interna", TOKEN);

        // Log de ERROR com a URI e a causa com a pilha, como o 500 genérico do ApiExceptionHandler (achado E3,
        // decisão do usuário em 01/12/2026): sem token, sem query string e sem a mensagem da exceção de fora.
        assertThat(output.getAll())
            .contains("ERROR")
            .contains("/employees/123456789")
            .contains(DataAccessResourceFailureException.class.getName() + ": " + CAUSE_MESSAGE)
            .contains("\tat " + ProblemDetailAuthenticationEntryPointTest.class.getName())
            .doesNotContain("Falha interna")
            .doesNotContain(TOKEN)
            .doesNotContain("consulta-ficticia");
    }

    // Falha de credencial continua 401 com WWW-Authenticate: Bearer (sem mudança)
    @Test
    void credentialFailureStillReturns401(CapturedOutput output) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint.commence(request(), response, new InvalidBearerTokenException("Autenticacao invalida."));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Bearer");
        JsonNode problem = objectMapper.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        assertThat(problem.path("title").asText()).isEqualTo("Não autenticado");
        assertThat(problem.path("detail").asText()).isEqualTo("Autenticação ausente, inválida ou expirada.");
        assertThat(output.getAll()).doesNotContain("ERROR").doesNotContain(TOKEN);
    }
}
