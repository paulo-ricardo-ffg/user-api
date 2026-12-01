package com.user.userapi.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.DefaultUriBuilderFactory;

/**
 * Cliente HTTP das rotas {@code /employees} da spec 003 para os testes ponta a ponta.
 *
 * <p>Usa o {@code HttpClient} da JDK ({@link JdkClientHttpRequestFactory}, Spring 6.1+), porque o
 * {@code HttpURLConnection} do {@code TestRestTemplate} padrão não envia {@code PATCH}. A raiz vem do
 * {@link TestRestTemplate} da aplicação (porta sorteada). Respostas 4xx e 5xx são devolvidas, nunca lançadas.
 *
 * <p>Toda senha temporária recebida numa resposta de sucesso é registrada em {@code secrets}, para a verificação de
 * logs (R003-18 CA-02). Nada é impresso.
 */
public final class EmployeeHttp {

    /** Campo da senha temporária nas respostas de cadastro, reativação e redefinição (design 003). */
    public static final String TEMPORARY_PASSWORD = "temporaryPassword";

    private final RestTemplate rest;
    private final ObjectMapper objectMapper;
    private final Set<String> secrets;

    public EmployeeHttp(TestRestTemplate testRestTemplate, ObjectMapper objectMapper, Set<String> secrets) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.secrets = Objects.requireNonNull(secrets, "secrets");
        HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        RestTemplate template = new RestTemplate(new JdkClientHttpRequestFactory(client));
        template.setUriTemplateHandler(new DefaultUriBuilderFactory(testRestTemplate.getRootUri()));
        template.setErrorHandler(new DefaultResponseErrorHandler() {
            @Override
            public boolean hasError(ClientHttpResponse response) {
                return false;
            }
        });
        this.rest = template;
    }

    public ResponseEntity<String> get(String bearer, String id) {
        return exchange(HttpMethod.GET, "/employees/" + id, null, bearer);
    }

    /** {@code GET /employees} com a query já montada (ex.: {@code "?status=INACTIVE&size=100"}, ou vazia). */
    public ResponseEntity<String> list(String bearer, String query) {
        return exchange(HttpMethod.GET, "/employees" + query, null, bearer);
    }

    public ResponseEntity<String> create(String bearer, String json) {
        return recordTemporaryPassword(exchange(HttpMethod.POST, "/employees", json, bearer));
    }

    public ResponseEntity<String> create(String bearer, String name, String email, String department, String role) {
        return create(bearer, """
            {"name": "%s", "email": "%s", "department": "%s", "role": "%s"}
            """.formatted(name, email, department, role));
    }

    public ResponseEntity<String> patch(String bearer, String id, String json) {
        return exchange(HttpMethod.PATCH, "/employees/" + id, json, bearer);
    }

    public ResponseEntity<String> delete(String bearer, String id) {
        return exchange(HttpMethod.DELETE, "/employees/" + id, null, bearer);
    }

    public ResponseEntity<String> reactivate(String bearer, String id) {
        return recordTemporaryPassword(exchange(HttpMethod.POST, "/employees/" + id + "/reactivate", null, bearer));
    }

    public ResponseEntity<String> passwordReset(String bearer, String id) {
        return recordTemporaryPassword(
            exchange(HttpMethod.POST, "/employees/" + id + "/password-reset", null, bearer));
    }

    /** Chamada genérica (método, caminho, corpo JSON opcional). */
    public ResponseEntity<String> exchange(HttpMethod method, String path, String json, String bearer) {
        HttpHeaders headers = new HttpHeaders();
        if (json != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        if (bearer != null) {
            headers.set(HttpHeaders.AUTHORIZATION, bearer);
        }
        return rest.exchange(path, method, new HttpEntity<>(json, headers), String.class);
    }

    // ---- leitura de respostas ----

    public JsonNode json(ResponseEntity<String> response) {
        try {
            return objectMapper.readTree(response.getBody());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public String temporaryPassword(ResponseEntity<String> response) {
        return json(response).get(TEMPORARY_PASSWORD).asText();
    }

    /** Funcionais de uma resposta de listagem, na ordem recebida. */
    public List<String> ids(ResponseEntity<String> response) {
        List<String> ids = new ArrayList<>();
        json(response).forEach(item -> ids.add(item.get("id").asText()));
        return ids;
    }

    public long totalCount(ResponseEntity<String> response) {
        return Long.parseLong(Objects.requireNonNull(response.getHeaders().getFirst("X-Total-Count")));
    }

    private ResponseEntity<String> recordTemporaryPassword(ResponseEntity<String> response) {
        if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
            JsonNode password = json(response).get(TEMPORARY_PASSWORD);
            if (password != null && !password.isNull()) {
                secrets.add(password.asText());
            }
        }
        return response;
    }
}
