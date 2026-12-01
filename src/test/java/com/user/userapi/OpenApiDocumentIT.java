package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.support.TestSecurityProperties;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T24: documento OpenAPI com a aplicação inteira (cadeia real do Spring Security e PostgreSQL de Testcontainers).
 * Escrito a partir de R002-22 CA-03 (Swagger UI e especificação públicas) e R002-26 CA-01 (rotas {@code /auth} com
 * corpos e erros, e esquema Bearer para chamar {@code /employees}).
 *
 * <p>Nenhuma requisição deste teste envia {@code Authorization}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class OpenApiDocumentIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final String BEARER = "bearerAuth";
    private static final String PROBLEM_JSON = "application/problem+json";

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        TestSecurityProperties.register(registry);
    }

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    /** R002-22 CA-03: Swagger UI e especificação respondem 200 sem token. */
    @ParameterizedTest
    @ValueSource(strings = {"/v3/api-docs", "/v3/api-docs/swagger-config", "/swagger-ui/index.html"})
    void swaggerAndApiDocsArePublic(String path) {
        ResponseEntity<String> response = rest.getForEntity(path, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotBlank();
    }

    /**
     * R002-22 CA-03: {@code /swagger-ui.html} (caminho divulgado no README) não é barrado pela cadeia: responde a
     * página ou o redirecionamento do springdoc para ela, nunca 401 ou 403.
     */
    @Test
    void swaggerUiEntryPointIsPublic() {
        ResponseEntity<String> response = rest.getForEntity("/swagger-ui.html", String.class);

        if (response.getStatusCode().is3xxRedirection()) {
            assertThat(response.getHeaders().getLocation()).isNotNull();
            assertThat(response.getHeaders().getLocation().getPath()).endsWith("/swagger-ui/index.html");
        } else {
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).contains("swagger-ui");
        }
    }

    /**
     * R002-26 CA-01: esquema bearer JWT presente; login e refresh sem requisito de segurança efetivo;
     * {@code /employees} e as rotas autenticadas de {@code /auth} com {@code bearerAuth}; as quatro rotas
     * {@code /auth} com corpo e respostas de erro em Problem Details.
     */
    @Test
    void documentsAuthRoutesAndBearerScheme() throws Exception {
        JsonNode doc = apiDocs();

        JsonNode scheme = doc.path("components").path("securitySchemes").path(BEARER);
        assertThat(scheme.path("type").asText()).isEqualTo("http");
        assertThat(scheme.path("scheme").asText()).isEqualTo("bearer");
        assertThat(scheme.path("bearerFormat").asText()).isEqualTo("JWT");

        // Rotas públicas: sem requisito efetivo.
        assertThat(effectiveSecurity(doc, "/auth/login", "post")).isEmpty();
        assertThat(effectiveSecurity(doc, "/auth/refresh", "post")).isEmpty();

        // Rotas protegidas: exigem bearerAuth.
        assertThat(effectiveSecurity(doc, "/auth/logout", "post")).containsExactly(BEARER);
        assertThat(effectiveSecurity(doc, "/auth/change-password", "post")).containsExactly(BEARER);
        assertThat(effectiveSecurity(doc, "/employees", "get")).containsExactly(BEARER);
        assertThat(effectiveSecurity(doc, "/employees", "post")).containsExactly(BEARER);
        assertThat(effectiveSecurity(doc, "/employees/{id}", "delete")).containsExactly(BEARER);

        // Corpos de requisição e respostas das quatro rotas /auth (design 002, "Contratos da API").
        assertRequestBody(doc, "/auth/login", "LoginRequest");
        assertRequestBody(doc, "/auth/refresh", "RefreshRequest");
        assertRequestBody(doc, "/auth/change-password", "ChangePasswordRequest");

        assertSuccess(doc, "/auth/login", "200", "TokenResponse");
        assertSuccess(doc, "/auth/refresh", "200", "TokenResponse");
        assertSuccess(doc, "/auth/logout", "204", null);
        assertSuccess(doc, "/auth/change-password", "204", null);

        assertProblemResponses(doc, "/auth/login", "400", "401", "415");
        assertProblemResponses(doc, "/auth/refresh", "400", "401", "403", "415");
        assertProblemResponses(doc, "/auth/logout", "401");
        assertProblemResponses(doc, "/auth/change-password", "400", "401", "415");
        assertProblemResponses(doc, "/employees/{id}", "401", "403");

        // Esquemas dos corpos documentados.
        JsonNode schemas = doc.path("components").path("schemas");
        assertThat(fieldNames(schemas.path("LoginRequest").path("properties"))).containsExactlyInAnyOrder(
            "id", "password");
        assertThat(fieldNames(schemas.path("RefreshRequest").path("properties"))).containsExactly("refreshToken");
        assertThat(fieldNames(schemas.path("ChangePasswordRequest").path("properties"))).containsExactlyInAnyOrder(
            "currentPassword", "newPassword");
        assertThat(fieldNames(schemas.path("TokenResponse").path("properties"))).containsExactlyInAnyOrder(
            "accessToken", "tokenType", "expiresIn", "refreshToken", "sessionExpiresAt", "passwordChangeRequired");

        // A descrição da Fase 2 dizia que a API não tinha segurança; esse aviso não pode mais aparecer.
        String description = doc.path("info").path("description").asText();
        assertThat(description).doesNotContain("não tem segurança").contains("Bearer");
    }

    /**
     * T18 (spec 003), R003-21 CA-01: as quatro rotas novas de funcionário com corpo, respostas de sucesso e erros em
     * Problem Details; a senha temporária documentada no POST, na reativação e na redefinição; o 403 da política
     * descrito no POST e no DELETE; a descrição geral sem "autorização pendente".
     */
    @Test
    void documentsEmployeeOperationsAndTemporaryPassword() throws Exception {
        JsonNode doc = apiDocs();

        // Todas as rotas novas exigem o Bearer.
        assertThat(effectiveSecurity(doc, "/employees/{id}", "get")).containsExactly(BEARER);
        assertThat(effectiveSecurity(doc, "/employees/{id}", "patch")).containsExactly(BEARER);
        assertThat(effectiveSecurity(doc, "/employees/{id}/reactivate", "post")).containsExactly(BEARER);
        assertThat(effectiveSecurity(doc, "/employees/{id}/password-reset", "post")).containsExactly(BEARER);

        // GET por id: 200 com o registro (sem senha).
        assertSuccessOf(doc, "/employees/{id}", "get", "200", "EmployeeResponse");
        assertProblemResponsesOf(doc, "/employees/{id}", "get", "401", "403", "404");

        // PATCH: corpo só JSON, 200 com o registro e todos os erros.
        JsonNode patchBody = operation(doc, "/employees/{id}", "patch").path("requestBody").path("content");
        assertThat(fieldNames(patchBody)).containsExactly("application/json");
        assertThat(patchBody.path("application/json").path("schema").path("$ref").asText())
            .endsWith("/UpdateEmployeeRequest");
        assertSuccessOf(doc, "/employees/{id}", "patch", "200", "EmployeeResponse");
        assertProblemResponsesOf(doc, "/employees/{id}", "patch", "400", "401", "403", "404", "409", "415");

        // Senha temporária: POST (201), reativação e redefinição (200), com no-store documentado.
        assertSuccessOf(doc, "/employees", "post", "201", "EmployeeWithTemporaryPasswordResponse");
        assertSuccessOf(doc, "/employees/{id}/reactivate", "post", "200", "EmployeeWithTemporaryPasswordResponse");
        assertSuccessOf(doc, "/employees/{id}/password-reset", "post", "200",
            "EmployeeWithTemporaryPasswordResponse");
        for (String[] route : new String[][] {
            {"/employees", "201"}, {"/employees/{id}/reactivate", "200"}, {"/employees/{id}/password-reset", "200"}}) {
            assertThat(operation(doc, route[0], "post").path("responses").path(route[1]).path("headers")
                .has("Cache-Control")).as("Cache-Control em POST %s", route[0]).isTrue();
        }
        assertProblemResponsesOf(doc, "/employees", "post", "400", "401", "403", "409", "415");
        assertProblemResponsesOf(doc, "/employees/{id}/reactivate", "post", "401", "403", "404", "409");
        assertProblemResponsesOf(doc, "/employees/{id}/password-reset", "post", "401", "403", "404");
        assertProblemResponsesOf(doc, "/employees/{id}", "delete", "401", "403", "404", "409");

        // 403 do POST e do DELETE cita a política, não só a troca de senha obrigatória.
        for (String[] route : new String[][] {{"/employees", "post"}, {"/employees/{id}", "delete"},
            {"/employees/{id}", "patch"}, {"/employees/{id}/reactivate", "post"},
            {"/employees/{id}/password-reset", "post"}}) {
            assertThat(operation(doc, route[0], route[1]).path("responses").path("403").path("description").asText())
                .as("403 de %s %s", route[1], route[0])
                .contains("política de autorização")
                .contains("troca de senha obrigatória");
        }

        // Esquemas: corpo do PATCH com os quatro campos; resposta com a senha temporária (exemplo fictício).
        JsonNode schemas = doc.path("components").path("schemas");
        assertThat(fieldNames(schemas.path("UpdateEmployeeRequest").path("properties")))
            .containsExactlyInAnyOrder("name", "email", "department", "role");
        JsonNode withPassword = schemas.path("EmployeeWithTemporaryPasswordResponse").path("properties");
        assertThat(fieldNames(withPassword)).containsExactlyInAnyOrder(
            "id", "name", "email", "department", "role", "status", "temporaryPassword");
        assertThat(withPassword.path("temporaryPassword").path("example").asText()).contains("Ficticia");
        assertThat(fieldNames(schemas.path("EmployeeResponse").path("properties")))
            .doesNotContain("temporaryPassword");

        // A descrição geral fala da autorização por cargo e não diz que ela está pendente.
        String description = doc.path("info").path("description").asText();
        assertThat(description).doesNotContainIgnoringCase("pendente").contains("Autorização");
    }

    /** T07 (spec 004), R004-05 CA-03: o OpenAPI não lista rota nem esquema de auditoria. */
    @Test
    void documentsNoAuditRoute() throws Exception {
        JsonNode doc = apiDocs();

        List<String> paths = fieldNames(doc.path("paths"));
        assertThat(paths).isNotEmpty().contains("/employees");
        assertThat(paths).noneMatch(path -> path.toLowerCase(java.util.Locale.ROOT).contains("audit"));
        assertThat(fieldNames(doc.path("components").path("schemas")))
            .noneMatch(schema -> schema.toLowerCase(java.util.Locale.ROOT).contains("audit"));
    }

    /**
     * T08 (spec 006), R006-04 CA-05: o documento não tem caminhos {@code /actuator} (o springdoc só os documenta com
     * {@code springdoc.show-actuator=true}, que não é configurado).
     */
    @Test
    void documentsNoActuatorPath() throws Exception {
        JsonNode doc = apiDocs();

        List<String> paths = fieldNames(doc.path("paths"));
        assertThat(paths).isNotEmpty().contains("/employees");
        assertThat(paths).noneMatch(path -> path.toLowerCase(java.util.Locale.ROOT).contains("actuator"));
        assertThat(doc.toString().toLowerCase(java.util.Locale.ROOT)).doesNotContain("/actuator");
    }

    private JsonNode apiDocs() throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/v3/api-docs", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return objectMapper.readTree(response.getBody());
    }

    private static JsonNode operation(JsonNode doc, String path, String method) {
        JsonNode operation = doc.path("paths").path(path).path(method);
        assertThat(operation.isObject()).as("operação %s %s documentada", method.toUpperCase(), path).isTrue();
        return operation;
    }

    /**
     * Nomes dos esquemas exigidos de fato pela operação: o {@code security} da operação, se existir (inclusive vazio),
     * substitui o global do documento (regra do OpenAPI 3).
     */
    private static List<String> effectiveSecurity(JsonNode doc, String path, String method) {
        JsonNode operation = operation(doc, path, method);
        JsonNode security = operation.has("security") ? operation.get("security") : doc.path("security");
        List<String> names = new ArrayList<>();
        security.forEach(requirement -> requirement.fieldNames().forEachRemaining(names::add));
        return names;
    }

    private static void assertRequestBody(JsonNode doc, String path, String schemaName) {
        JsonNode ref = operation(doc, path, "post").path("requestBody").path("content")
            .path("application/json").path("schema").path("$ref");
        assertThat(ref.asText()).as("corpo de POST %s", path).endsWith("/" + schemaName);
    }

    private static void assertSuccess(JsonNode doc, String path, String status, String schemaName) {
        JsonNode response = operation(doc, path, "post").path("responses").path(status);
        assertThat(response.isObject()).as("resposta %s de POST %s", status, path).isTrue();
        if (schemaName != null) {
            assertThat(response.path("content").path("application/json").path("schema").path("$ref").asText())
                .endsWith("/" + schemaName);
        }
    }

    private static void assertProblemResponses(JsonNode doc, String path, String... statuses) {
        JsonNode pathItem = doc.path("paths").path(path);
        String method = pathItem.has("post") ? "post" : "delete";
        JsonNode responses = operation(doc, path, method).path("responses");
        for (String status : statuses) {
            JsonNode ref = responses.path(status).path("content").path(PROBLEM_JSON).path("schema").path("$ref");
            assertThat(ref.asText()).as("resposta %s de %s %s em Problem Details", status, method, path)
                .endsWith("/ProblemDetail");
        }
    }

    private static void assertSuccessOf(JsonNode doc, String path, String method, String status, String schemaName) {
        JsonNode response = operation(doc, path, method).path("responses").path(status);
        assertThat(response.isObject()).as("resposta %s de %s %s", status, method, path).isTrue();
        assertThat(response.path("content").path("application/json").path("schema").path("$ref").asText())
            .as("esquema da resposta %s de %s %s", status, method, path)
            .endsWith("/" + schemaName);
    }

    private static void assertProblemResponsesOf(JsonNode doc, String path, String method, String... statuses) {
        JsonNode responses = operation(doc, path, method).path("responses");
        for (String status : statuses) {
            JsonNode ref = responses.path(status).path("content").path(PROBLEM_JSON).path("schema").path("$ref");
            assertThat(ref.asText()).as("resposta %s de %s %s em Problem Details", status, method, path)
                .endsWith("/ProblemDetail");
        }
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
