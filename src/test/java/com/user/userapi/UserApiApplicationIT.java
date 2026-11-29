package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T23: whole application against a real PostgreSQL (Testcontainers). Replaces the Initializr
 * {@code UserApiApplicationTests} (design, Dúvida 2 = B).
 *
 * <p>Each test only looks at the records it created (filter by its own unique e-mail), so the tests do not
 * depend on each other nor on the default page size.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class UserApiApplicationIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final String NOT_FOUND_TITLE = "Recurso não encontrado";
    private static final String METHOD_NOT_ALLOWED_TITLE = "Método não permitido";
    private static final String BAD_REQUEST_TITLE = "Requisição inválida";

    /** Fragments that must never reach a response body (R001-12 CA-01). */
    private static final List<String> INTERNAL_FRAGMENTS = List.of(
        "Exception", "exception", "trace", "at com.", "at org.", "java.", "org.springframework", "org.hibernate",
        "SQL", "PSQL", "static resource", "No static");

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private Flyway flyway;

    @Autowired
    private Environment environment;

    private ResponseEntity<String> postEmployee(String json) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.postForEntity("/employees", new HttpEntity<>(json, headers), String.class);
    }

    /** GET with an already encoded relative URI (no template expansion, so {@code %00} reaches the server). */
    private ResponseEntity<String> getRaw(String encodedRelativeUri) {
        return rest.exchange(RequestEntity.get(URI.create(encodedRelativeUri)).build(), String.class);
    }

    private List<String> listedIds(String url) throws Exception {
        ResponseEntity<String> response = rest.getForEntity(url, String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode array = objectMapper.readTree(response.getBody());
        assertThat(array.isArray()).isTrue();
        List<String> ids = new ArrayList<>();
        array.forEach(item -> ids.add(item.get("id").asText()));
        return ids;
    }

    private void assertProblem(ResponseEntity<String> response, HttpStatus status) throws Exception {
        assertThat(response.getStatusCode()).as("status (body: %s)", response.getBody()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .as("Content-Type %s", response.getHeaders().getContentType()).isTrue();
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("status").asInt()).isEqualTo(status.value());
        assertThat(INTERNAL_FRAGMENTS).allSatisfy(fragment ->
            assertThat(response.getBody()).as("no internal detail").doesNotContain(fragment));
    }

    private void assertBadRequestOn(ResponseEntity<String> response, String field) throws Exception {
        assertProblem(response, HttpStatus.BAD_REQUEST);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("title").asText()).isEqualTo(BAD_REQUEST_TITLE);
        List<String> fields = new ArrayList<>();
        body.path("errors").forEach(error -> fields.add(error.get("field").asText()));
        assertThat(fields).contains(field);
    }

    // R001-13 CA-01: Flyway creates the schema and Hibernate only validates it
    @Test
    void contextLoadsWithMigrationsAndValidate() {
        MigrationInfo[] applied = flyway.info().applied();

        assertThat(applied).extracting(info -> info.getVersion().getVersion()).contains("1");
        assertThat(applied).allSatisfy(info -> assertThat(info.getState().isFailed()).isFalse());
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
    }

    // R001-08 CA-01, R001-09 CA-01, CA-06, R001-11 CA-01: POST -> GET -> DELETE -> GET default / INACTIVE
    @Test
    void createListAndDeactivateEndToEnd() throws Exception {
        ResponseEntity<String> created = postEmployee("""
            {"name": "  Ana Souza  ", "email": " Ana.Souza.E2E@ITAU-UNIBANCO.COM.BR ",
             "department": "Tecnologia", "role": "TEAM_MEMBER"}
            """);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode body = objectMapper.readTree(created.getBody());
        String id = body.get("id").asText();
        assertThat(id).matches("[1-9][0-9]{8}");
        assertThat(created.getHeaders().getLocation()).hasToString("/employees/" + id);
        assertThat(body.get("name").asText()).isEqualTo("Ana Souza");
        assertThat(body.get("email").asText()).isEqualTo("ana.souza.e2e@itau-unibanco.com.br");
        assertThat(body.get("status").asText()).isEqualTo("ACTIVE");

        String mine = "/employees?email=ana.souza.e2e@itau-unibanco.com.br";
        assertThat(listedIds(mine)).containsExactly(id);

        ResponseEntity<Void> deleted = rest.exchange("/employees/" + id, HttpMethod.DELETE, null, Void.class);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(listedIds(mine)).isEmpty();
        assertThat(listedIds(mine + "&status=INACTIVE")).containsExactly(id);

        ResponseEntity<Void> deletedAgain = rest.exchange("/employees/" + id, HttpMethod.DELETE, null, Void.class);
        assertThat(deletedAgain.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // R001-05 CA-01, CA-03: the real stack answers 409 in Problem Details for a duplicated e-mail
    @Test
    void duplicateEmailReturns409EndToEnd() throws Exception {
        String json = """
            {"name": "Bruno Lima", "email": "bruno.lima.e2e@itau-unibanco.com.br",
             "department": "Arquitetura", "role": "COORD"}
            """;
        assertThat(postEmployee(json).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<String> duplicated = postEmployee(json.replace("bruno.lima.e2e", "BRUNO.LIMA.E2E"));

        assertThat(duplicated.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicated.getHeaders().getContentType()).isNotNull();
        assertThat(duplicated.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .isTrue();
        assertThat(objectMapper.readTree(duplicated.getBody()).get("status").asInt()).isEqualTo(409);
        assertThat(listedIds("/employees?email=bruno.lima.e2e@itau-unibanco.com.br")).hasSize(1);
    }

    // R001-08 CA-02 with the real application.yaml (fail on unknown properties)
    @Test
    void unknownPropertyIsRejectedEndToEnd() throws Exception {
        ResponseEntity<String> response = postEmployee("""
            {"name": "Carla Dias", "email": "carla.dias.e2e@itau-unibanco.com.br",
             "department": "Tecnologia", "role": "COORD", "status": "INACTIVE"}
            """);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(listedIds("/employees?email=carla.dias.e2e")).isEmpty();
    }

    // R001-11 CA-03: invalid id format -> 404 through the whole stack (never 400)
    @ParameterizedTest
    @ValueSource(strings = {"abc", "12345678", "012345678"})
    void deleteWithInvalidFormatReturns404EndToEnd(String id) throws Exception {
        ResponseEntity<String> response = rest.exchange("/employees/" + id, HttpMethod.DELETE, null, String.class);

        assertProblem(response, HttpStatus.NOT_FOUND);
    }

    // R001-10 CA-06: a huge page on the real database -> 200 with [] and the real total, never 500
    @Test
    void hugePageReturnsEmptyArrayEndToEnd() throws Exception {
        assertThat(postEmployee("""
            {"name": "Diego Alves", "email": "diego.alves.e2e@itau-unibanco.com.br",
             "department": "E-commerce", "role": "TEAM_MEMBER"}
            """).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<String> response = rest.getForEntity(
            "/employees?email=diego.alves.e2e@itau-unibanco.com.br&page=21474837&size=100", String.class);

        assertThat(response.getStatusCode()).as("status (body: %s)", response.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode array = objectMapper.readTree(response.getBody());
        assertThat(array.isArray()).isTrue();
        assertThat(array).isEmpty();
        assertThat(response.getHeaders().getFirst("X-Total-Count")).isEqualTo("1");
        assertThat(response.getHeaders().getFirst("X-Page")).isEqualTo("21474837");
        assertThat(response.getHeaders().getFirst(HttpHeaders.LINK))
            .contains("page=0&size=100>; rel=\"last\"")
            .contains("page=0&size=100>; rel=\"prev\"");
    }

    // R001-10 CA-06: the exact example of the spec, without filters
    @Test
    void hugePageWithoutFiltersReturns200EndToEnd() throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/employees?page=21474837&size=100", String.class);

        assertThat(response.getStatusCode()).as("status (body: %s)", response.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(response.getBody())).isEmpty();
        assertThat(response.getHeaders().getFirst("X-Total-Count")).matches("[0-9]+");
    }

    // R001-12 CA-03: a route that does not exist -> our 404, in Portuguese
    @Test
    void unknownRouteReturnsOurNotFoundEndToEnd() throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/inexistente", String.class);

        assertProblem(response, HttpStatus.NOT_FOUND);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("title").asText()).isEqualTo(NOT_FOUND_TITLE);
        assertThat(body.get("detail").asText()).doesNotContainIgnoringCase("resource").doesNotContain("No ");
    }

    // R001-12 CA-03: GET /employees/{id} (target of Location until Phase 3) only accepts DELETE -> our 405
    @Test
    void getOnDeleteOnlyRouteReturnsOurMethodNotAllowedEndToEnd() throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/employees/123456789", String.class);

        assertProblem(response, HttpStatus.METHOD_NOT_ALLOWED);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("title").asText()).isEqualTo(METHOD_NOT_ALLOWED_TITLE);
        assertThat(body.get("detail").asText()).doesNotContain("not supported").doesNotContain("Request method");
        assertThat(response.getHeaders().getAllow()).contains(HttpMethod.DELETE).doesNotContain(HttpMethod.GET);
    }

    // R001-03 CA-04 on the real database: NUL or line break in the name -> 400 on name, never 500
    @ParameterizedTest
    @ValueSource(strings = {"Ana\\u0000Souza", "Ana\\nSouza"})
    void nameWithControlCharacterReturns400EndToEnd(String jsonEscapedName) throws Exception {
        String email = "controle." + Math.abs(jsonEscapedName.hashCode()) + ".e2e@itau-unibanco.com.br";

        ResponseEntity<String> response = postEmployee("""
            {"name": "%s", "email": "%s", "department": "Tecnologia", "role": "COORD"}
            """.formatted(jsonEscapedName, email));

        assertBadRequestOn(response, "name");
        assertThat(listedIds("/employees?email=" + email)).isEmpty();
    }

    // R001-09 CA-08 on the real database: %00 or line break in the name/e-mail filter -> 400, never 500
    @ParameterizedTest
    @ValueSource(strings = {"name=%00", "name=Ana%00", "email=%00", "name=Ana%0ASouza"})
    void filterWithControlCharacterReturns400EndToEnd(String query) throws Exception {
        ResponseEntity<String> response = getRaw("/employees?" + query);

        assertBadRequestOn(response, query.substring(0, query.indexOf('=')));
    }

    // Design, correção 7: the fallback /error page never shows stack trace, message or exception
    @Test
    void errorEndpointDoesNotExposeInternals() {
        ResponseEntity<String> response = rest.getForEntity("/error?trace=true&message=true&errors=true",
            String.class);

        assertThat(response.getBody()).isNotNull()
            .doesNotContain("\"trace\"")
            .doesNotContain("\"exception\"")
            .doesNotContain("\"message\"")
            .doesNotContain("at org.")
            .doesNotContain("java.");
    }

    // Design, correção 7: server.error.* explicitly locked down in application.yaml (not just Boot defaults)
    @Test
    void serverErrorPropertiesAreLockedDown() {
        assertThat(environment.getProperty("server.error.include-stacktrace")).isEqualTo("never");
        assertThat(environment.getProperty("server.error.include-message")).isEqualTo("never");
        assertThat(environment.getProperty("server.error.include-binding-errors")).isEqualTo("never");
        assertThat(environment.getProperty("server.error.include-exception")).isEqualTo("false");
    }
}
