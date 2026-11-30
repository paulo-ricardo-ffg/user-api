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
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T23: a aplicação inteira contra um PostgreSQL real (Testcontainers). Substitui o
 * {@code UserApiApplicationTests} do Initializr (design, Dúvida 2 = B).
 *
 * <p>Cada teste só olha os registros que criou (filtra pelo próprio e-mail único), para que os testes não
 * dependam uns dos outros nem do tamanho de página padrão.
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

    /** Fragmentos que nunca podem chegar ao corpo de uma resposta (R001-12 CA-01). */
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

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private ResponseEntity<String> postEmployee(String json) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.postForEntity("/employees", new HttpEntity<>(json, headers), String.class);
    }

    /** GET com URI relativa já codificada (sem expandir template, para {@code %00} chegar ao servidor). */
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

    // R001-13 CA-01: o Flyway cria o schema e o Hibernate só o valida
    @Test
    void contextLoadsWithMigrationsAndValidate() {
        MigrationInfo[] applied = flyway.info().applied();

        assertThat(applied).extracting(info -> info.getVersion().getVersion()).contains("1");
        assertThat(applied).allSatisfy(info -> assertThat(info.getState().isFailed()).isFalse());
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
    }

    // R001-08 CA-01, R001-09 CA-01, CA-06, R001-11 CA-01: POST -> GET -> DELETE -> GET padrão / INACTIVE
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

        // R002-02 CA-02: o cadastro criou a conta EMPLOYEE, sem senha utilizável e com troca obrigatória
        assertThat(jdbcTemplate.queryForList(
            "SELECT type, employee_id, password_hash, password_change_required FROM accounts WHERE id = ?", id))
            .singleElement()
            .satisfies(row -> {
                assertThat(row.get("type")).isEqualTo("EMPLOYEE");
                assertThat(row.get("employee_id")).isEqualTo(id);
                assertThat(row.get("password_hash")).isNull();
                assertThat(row.get("password_change_required")).isEqualTo(true);
            });

        String mine = "/employees?email=ana.souza.e2e@itau-unibanco.com.br";
        assertThat(listedIds(mine)).containsExactly(id);

        ResponseEntity<Void> deleted = rest.exchange("/employees/" + id, HttpMethod.DELETE, null, Void.class);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(listedIds(mine)).isEmpty();
        assertThat(listedIds(mine + "&status=INACTIVE")).containsExactly(id);

        ResponseEntity<Void> deletedAgain = rest.exchange("/employees/" + id, HttpMethod.DELETE, null, Void.class);
        assertThat(deletedAgain.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // R001-05 CA-01, CA-03: a pilha real responde 409 em Problem Details para e-mail duplicado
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

    // R001-08 CA-02 com o application.yaml real (falha em propriedades desconhecidas)
    @Test
    void unknownPropertyIsRejectedEndToEnd() throws Exception {
        ResponseEntity<String> response = postEmployee("""
            {"name": "Carla Dias", "email": "carla.dias.e2e@itau-unibanco.com.br",
             "department": "Tecnologia", "role": "COORD", "status": "INACTIVE"}
            """);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(listedIds("/employees?email=carla.dias.e2e")).isEmpty();
    }

    // R001-11 CA-03: formato de id inválido -> 404 pela pilha inteira (nunca 400)
    @ParameterizedTest
    @ValueSource(strings = {"abc", "12345678", "012345678"})
    void deleteWithInvalidFormatReturns404EndToEnd(String id) throws Exception {
        ResponseEntity<String> response = rest.exchange("/employees/" + id, HttpMethod.DELETE, null, String.class);

        assertProblem(response, HttpStatus.NOT_FOUND);
    }

    // R001-10 CA-06: página enorme no banco real -> 200 com [] e o total real, nunca 500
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

    // R001-10 CA-06: o exemplo exato da spec, sem filtros
    @Test
    void hugePageWithoutFiltersReturns200EndToEnd() throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/employees?page=21474837&size=100", String.class);

        assertThat(response.getStatusCode()).as("status (body: %s)", response.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(response.getBody())).isEmpty();
        assertThat(response.getHeaders().getFirst("X-Total-Count")).matches("[0-9]+");
    }

    // R001-12 CA-03: rota inexistente -> nosso 404, em português
    @Test
    void unknownRouteReturnsOurNotFoundEndToEnd() throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/inexistente", String.class);

        assertProblem(response, HttpStatus.NOT_FOUND);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("title").asText()).isEqualTo(NOT_FOUND_TITLE);
        assertThat(body.get("detail").asText()).doesNotContainIgnoringCase("resource").doesNotContain("No ");
    }

    // R001-12 CA-03: GET /employees/{id} (destino do Location até a Fase 3) só aceita DELETE -> nosso 405
    @Test
    void getOnDeleteOnlyRouteReturnsOurMethodNotAllowedEndToEnd() throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/employees/123456789", String.class);

        assertProblem(response, HttpStatus.METHOD_NOT_ALLOWED);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("title").asText()).isEqualTo(METHOD_NOT_ALLOWED_TITLE);
        assertThat(body.get("detail").asText()).doesNotContain("not supported").doesNotContain("Request method");
        assertThat(response.getHeaders().getAllow()).contains(HttpMethod.DELETE).doesNotContain(HttpMethod.GET);
    }

    // R001-03 CA-04 no banco real: NUL ou quebra de linha no nome -> 400 em name, nunca 500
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

    // R001-06 CA-02 no banco real (revisão de segurança de 29/11/2026): NUL no filtro de departamento -> 400
    @ParameterizedTest
    @ValueSource(strings = {"department=Tecnologia%00", "department=%00"})
    void departmentFilterWithControlCharacterReturns400EndToEnd(String query) throws Exception {
        assertBadRequestOn(getRaw("/employees?" + query), "department");
    }

    // R001-06 CA-02 no banco real (revisão de segurança de 29/11/2026): NUL no departamento do POST -> 400
    @Test
    void departmentWithControlCharacterReturns400EndToEnd() throws Exception {
        String email = "departamento.nul.e2e@itau-unibanco.com.br";

        ResponseEntity<String> response = postEmployee("""
            {"name": "Ana Souza", "email": "%s", "department": "Tecnologia\\u0000", "role": "COORD"}
            """.formatted(email));

        assertBadRequestOn(response, "department");
        assertThat(listedIds("/employees?email=" + email)).isEmpty();
    }

    // R001-09 CA-08 no banco real: %00 ou quebra de linha no filtro de nome/e-mail -> 400, nunca 500
    @ParameterizedTest
    @ValueSource(strings = {"name=%00", "name=Ana%00", "email=%00", "name=Ana%0ASouza"})
    void filterWithControlCharacterReturns400EndToEnd(String query) throws Exception {
        ResponseEntity<String> response = getRaw("/employees?" + query);

        assertBadRequestOn(response, query.substring(0, query.indexOf('=')));
    }

    // Design, correção 7: a página de fallback /error nunca mostra stack trace, mensagem ou exceção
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

    // Design, correção 7: server.error.* travado explicitamente no application.yaml (não só padrões do Boot)
    @Test
    void serverErrorPropertiesAreLockedDown() {
        assertThat(environment.getProperty("server.error.include-stacktrace")).isEqualTo("never");
        assertThat(environment.getProperty("server.error.include-message")).isEqualTo("never");
        assertThat(environment.getProperty("server.error.include-binding-errors")).isEqualTo("never");
        assertThat(environment.getProperty("server.error.include-exception")).isEqualTo("false");
    }
}
