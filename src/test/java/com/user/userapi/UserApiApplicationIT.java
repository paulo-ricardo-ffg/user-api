package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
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
import org.springframework.http.ResponseEntity;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T23: whole application against a real PostgreSQL (Testcontainers). Replaces the Initializr
 * {@code UserApiApplicationTests} (design, Dúvida 2 = B).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class UserApiApplicationIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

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

    private List<String> listedIds(String url) throws Exception {
        ResponseEntity<String> response = rest.getForEntity(url, String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode array = objectMapper.readTree(response.getBody());
        assertThat(array.isArray()).isTrue();
        List<String> ids = new ArrayList<>();
        array.forEach(item -> ids.add(item.get("id").asText()));
        return ids;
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

        assertThat(listedIds("/employees")).contains(id);

        ResponseEntity<Void> deleted = rest.exchange("/employees/" + id, HttpMethod.DELETE, null, Void.class);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(listedIds("/employees")).doesNotContain(id);
        assertThat(listedIds("/employees?status=INACTIVE")).contains(id);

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
}
