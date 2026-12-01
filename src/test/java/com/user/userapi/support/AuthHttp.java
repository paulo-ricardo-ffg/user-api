package com.user.userapi.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * Cliente HTTP das rotas {@code /auth} e {@code /employees} para os testes ponta a ponta, sobre o
 * {@link TestRestTemplate} da aplicação real.
 *
 * <p>Toda senha enviada e todo token recebido são registrados em {@code secrets}, para a verificação de logs
 * (R002-24 CA-02). Nada é impresso.
 */
public final class AuthHttp {

    /** Tokens de uma resposta 200 de login ou refresh ({@code toString} mascarado). */
    public record Tokens(String accessToken, String refreshToken, String tokenType, long expiresIn,
                         Instant sessionExpiresAt, boolean passwordChangeRequired) {

        public String bearer() {
            return "Bearer " + accessToken;
        }

        @Override
        public String toString() {
            return "Tokens[accessToken=***, refreshToken=***, expiresIn=" + expiresIn + "]";
        }
    }

    private final TestRestTemplate rest;
    private final ObjectMapper objectMapper;
    private final Set<String> secrets;

    public AuthHttp(TestRestTemplate rest, ObjectMapper objectMapper, Set<String> secrets) {
        this.rest = Objects.requireNonNull(rest, "rest");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.secrets = Objects.requireNonNull(secrets, "secrets");
    }

    // ---- /auth ----

    public ResponseEntity<String> login(String id, String password) {
        if (password != null) {
            secrets.add(password);
        }
        ObjectNode body = JsonNodeFactory.instance.objectNode();
        body.put("id", id);
        body.put("password", password);
        return record(post("/auth/login", body.toString(), null));
    }

    /** Login que precisa dar certo (200). */
    public Tokens loginOk(AuthFixtures.TestAccount account) {
        return loginOk(account.id(), account.password());
    }

    public Tokens loginOk(String id, String password) {
        ResponseEntity<String> response = login(id, password);
        assertThat(response.getStatusCode()).as("login (body: %s)", safeBody(response)).isEqualTo(HttpStatus.OK);
        return tokens(response);
    }

    public ResponseEntity<String> refresh(String refreshToken) {
        ObjectNode body = JsonNodeFactory.instance.objectNode();
        body.put("refreshToken", refreshToken);
        return record(post("/auth/refresh", body.toString(), null));
    }

    /** Refresh que precisa dar certo (200). */
    public Tokens refreshOk(String refreshToken) {
        ResponseEntity<String> response = refresh(refreshToken);
        assertThat(response.getStatusCode()).as("refresh (body: %s)", safeBody(response)).isEqualTo(HttpStatus.OK);
        return tokens(response);
    }

    public ResponseEntity<String> logout(String bearer) {
        return post("/auth/logout", null, bearer);
    }

    public ResponseEntity<String> changePassword(String bearer, String currentPassword, String newPassword) {
        secrets.add(currentPassword);
        secrets.add(newPassword);
        ObjectNode body = JsonNodeFactory.instance.objectNode();
        body.put("currentPassword", currentPassword);
        body.put("newPassword", newPassword);
        return post("/auth/change-password", body.toString(), bearer);
    }

    // ---- /employees ----

    public ResponseEntity<String> listEmployees(String bearer) {
        return rest.exchange("/employees", HttpMethod.GET, new HttpEntity<>(headers(bearer, false)), String.class);
    }

    public ResponseEntity<String> createEmployee(String bearer, String json) {
        return rest.exchange("/employees", HttpMethod.POST, new HttpEntity<>(json, headers(bearer, true)),
            String.class);
    }

    public ResponseEntity<String> deleteEmployee(String bearer, String id) {
        return rest.exchange("/employees/" + id, HttpMethod.DELETE, new HttpEntity<>(headers(bearer, false)),
            String.class);
    }

    // ---- leitura de respostas e tokens ----

    public JsonNode json(ResponseEntity<String> response) {
        try {
            return objectMapper.readTree(response.getBody());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Tokens tokens(ResponseEntity<String> response) {
        JsonNode body = json(response);
        return new Tokens(body.get("accessToken").asText(), body.get("refreshToken").asText(),
            body.get("tokenType").asText(), body.get("expiresIn").asLong(),
            Instant.parse(body.get("sessionExpiresAt").asText()), body.get("passwordChangeRequired").asBoolean());
    }

    /** Cabeçalho JOSE do JWT (sem validar a assinatura; a validação é da aplicação). */
    public JsonNode jwtHeader(String jwt) {
        return decodePart(jwt, 0);
    }

    /** Claims do JWT (sem validar a assinatura; a validação é da aplicação). */
    public JsonNode jwtClaims(String jwt) {
        return decodePart(jwt, 1);
    }

    /** Campos {@code field} dos erros de um 400. */
    public List<String> errorFields(ResponseEntity<String> response) {
        List<String> fields = new ArrayList<>();
        json(response).path("errors").forEach(error -> fields.add(error.get("field").asText()));
        return fields;
    }

    private JsonNode decodePart(String jwt, int index) {
        String[] parts = jwt.split("\\.");
        assertThat(parts).as("JWT com três partes").hasSize(3);
        try {
            return objectMapper.readTree(new String(Base64.getUrlDecoder().decode(parts[index]),
                StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private ResponseEntity<String> post(String path, String json, String bearer) {
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(json, headers(bearer, json != null)),
            String.class);
    }

    private static HttpHeaders headers(String bearer, boolean jsonBody) {
        HttpHeaders headers = new HttpHeaders();
        if (jsonBody) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        if (bearer != null) {
            headers.set(HttpHeaders.AUTHORIZATION, bearer);
        }
        return headers;
    }

    /** Registra os tokens de uma resposta 200 como segredos. */
    private ResponseEntity<String> record(ResponseEntity<String> response) {
        if (response.getStatusCode() == HttpStatus.OK) {
            Tokens tokens = tokens(response);
            secrets.add(tokens.accessToken());
            secrets.add(tokens.refreshToken());
        }
        return response;
    }

    /** Corpo para mensagens de asserção, sem tokens (uma resposta 200 de login/refresh nunca é mostrada). */
    private static String safeBody(ResponseEntity<String> response) {
        return response.getStatusCode() == HttpStatus.OK ? "<omitido>" : response.getBody();
    }
}
