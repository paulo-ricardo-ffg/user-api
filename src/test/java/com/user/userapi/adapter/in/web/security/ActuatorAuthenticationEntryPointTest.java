package com.user.userapi.adapter.in.web.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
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
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InsufficientAuthenticationException;

/**
 * Entry point da cadeia do Actuator (spec 006, R006-03 CA-01 e CA-02; Dúvida 11 = A). Os textos esperados vêm do
 * design ("Contratos da API (Actuator)" e "Entry point do Actuator"), não do código. Valores fictícios.
 */
@ExtendWith(OutputCaptureExtension.class)
class ActuatorAuthenticationEntryPointTest {

    private static final String TITLE = "Não autenticado";
    private static final String DETAIL = "Credencial ausente ou inválida.";
    private static final String INTERNAL_ERROR_TITLE = "Erro interno";
    private static final String INTERNAL_ERROR_DETAIL = "Erro interno. Tente novamente mais tarde.";
    private static final String PASSWORD = "Senha-Tecnica-Ficticia-1";
    private static final String BASIC = "Basic " + Base64.getEncoder()
        .encodeToString(("tecnico-ficticio:" + PASSWORD).getBytes(StandardCharsets.UTF_8));
    private static final String EXCEPTION_MESSAGE = "mensagem ficticia da excecao com detalhes internos";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ActuatorAuthenticationEntryPoint entryPoint = new ActuatorAuthenticationEntryPoint(objectMapper);

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/metrics");
        request.setQueryString("tag=consulta-ficticia");
        request.addHeader(HttpHeaders.AUTHORIZATION, BASIC);
        return request;
    }

    @Test
    void writesProblem401WithBasicChallenge() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint.commence(request(), response, new InsufficientAuthenticationException("sem credencial"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Basic realm=\"actuator\"");
        assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).isNull();
        JsonNode problem = objectMapper.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        assertThat(problem.path("type").asText()).isEqualTo("about:blank");
        assertThat(problem.path("title").asText()).isEqualTo(TITLE);
        assertThat(problem.path("status").asInt()).isEqualTo(401);
        assertThat(problem.path("detail").asText()).isEqualTo(DETAIL);
        assertThat(problem.path("instance").asText()).isEqualTo("/actuator/metrics");
        assertThat(problem.size()).isEqualTo(5);
    }

    // A mensagem da exceção nunca chega à resposta; tipos diferentes de falha dão o mesmo corpo
    @Test
    void neverUsesExceptionMessage() throws Exception {
        MockHttpServletResponse insufficient = new MockHttpServletResponse();
        MockHttpServletResponse badCredentials = new MockHttpServletResponse();

        entryPoint.commence(request(), insufficient, new InsufficientAuthenticationException(EXCEPTION_MESSAGE));
        entryPoint.commence(request(), badCredentials, new BadCredentialsException(EXCEPTION_MESSAGE));

        String first = insufficient.getContentAsString(StandardCharsets.UTF_8);
        String second = badCredentials.getContentAsString(StandardCharsets.UTF_8);
        assertThat(first).isEqualTo(second);
        assertThat(first).doesNotContain(EXCEPTION_MESSAGE).doesNotContain(PASSWORD).doesNotContain(BASIC)
            .doesNotContain("consulta-ficticia").doesNotContain("Exception");
        assertThat(badCredentials.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Basic realm=\"actuator\"");
    }

    @Test
    void infrastructureFailureIs500WithoutChallenge() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthenticationServiceException failure = new AuthenticationServiceException(EXCEPTION_MESSAGE,
            new DataAccessResourceFailureException("mensagem ficticia da causa"));

        entryPoint.commence(request(), response, failure);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isNull();
        assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        JsonNode problem = objectMapper.readTree(body);
        assertThat(problem.path("title").asText()).isEqualTo(INTERNAL_ERROR_TITLE);
        assertThat(problem.path("status").asInt()).isEqualTo(500);
        assertThat(problem.path("detail").asText()).isEqualTo(INTERNAL_ERROR_DETAIL);
        assertThat(problem.path("instance").asText()).isEqualTo("/actuator/metrics");
        assertThat(body).doesNotContain(EXCEPTION_MESSAGE).doesNotContain("DataAccess")
            .doesNotContain("mensagem ficticia da causa");
    }

    /**
     * Design 006 (linha do entry point, decisão do usuário em 01/12/2026): log de ERROR com a URI (sem query string e
     * sem credencial) e a causa com a pilha, mesma regra do {@code ProblemDetailAuthenticationEntryPoint} depois do
     * E3.1. A mensagem da exceção de fora não é registrada.
     */
    @Test
    void logHasCauseWithStackAndUriWithoutCredential(CapturedOutput output) throws Exception {
        String causeMessage = "mensagem ficticia da causa de infraestrutura";
        AuthenticationServiceException failure = new AuthenticationServiceException(EXCEPTION_MESSAGE,
            new DataAccessResourceFailureException(causeMessage));

        entryPoint.commence(request(), new MockHttpServletResponse(), failure);
        // Falha de credencial não gera log nenhum
        int mark = output.getAll().length();
        entryPoint.commence(request(), new MockHttpServletResponse(), new BadCredentialsException(EXCEPTION_MESSAGE));

        assertThat(output.getAll())
            .contains("ERROR")
            .contains("/actuator/metrics")
            .contains(DataAccessResourceFailureException.class.getName() + ": " + causeMessage)
            .contains("\tat " + ActuatorAuthenticationEntryPointTest.class.getName())
            .doesNotContain(EXCEPTION_MESSAGE)
            .doesNotContain(PASSWORD)
            .doesNotContain(BASIC)
            .doesNotContain("consulta-ficticia");
        assertThat(output.getAll().substring(mark)).doesNotContain("ERROR").doesNotContain("actuator");
    }
}
