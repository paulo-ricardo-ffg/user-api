package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.user.userapi.support.AuthFixtures;
import com.user.userapi.support.AuthFixtures.TestAccount;
import com.user.userapi.support.AuthHttp;
import com.user.userapi.support.AuthHttp.Tokens;
import com.user.userapi.support.EmployeeHttp;
import com.user.userapi.support.PermissionScenario;
import com.user.userapi.support.PermissionScenario.Actor;
import com.user.userapi.support.PermissionScenario.Target;
import com.user.userapi.support.TestSecurityProperties;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T19 (spec 003): matriz de permissões ponta a ponta, por HTTP contra a aplicação real e PostgreSQL de Testcontainers,
 * com atores que fazem login de verdade (R003-17 CA-02, R003-22 CA-01).
 *
 * <p><b>Origem dos esperados:</b> os valores dos {@code @CsvSource} foram digitados a partir da matriz do R003-17 e
 * da seção 5 do prompt mestre ("Tradução em códigos por operação"), nunca derivados do código (constitution 5). Cada
 * invocação cria um cenário novo ({@link PermissionScenario}): {@code TM-T}, {@code COORD-T}, {@code MGR-T} e um
 * {@code ADMIN} como atores; alvos são outras pessoas ({@code TM_T} = outro TEAM_MEMBER de Tecnologia), o próprio
 * ator ({@code SELF}), a funcional de um ADMIN, uma funcional livre ({@code MISSING}) e uma inválida
 * ({@code INVALID}). A coluna {@code inactive} deixa o alvo inativo antes da chamada.
 *
 * <p>Toda resposta de erro é conferida no banco: o funcionário, a conta e as sessões do alvo não mudam
 * (R003-03 CA-06).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuthorizationMatrixIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final Set<String> SECRETS = ConcurrentHashMap.newKeySet();

    private static final String FORBIDDEN_TITLE = "Acesso negado";
    private static final String POLICY_FORBIDDEN_DETAIL = "Você não tem permissão para esta operação.";
    private static final String MUST_CHANGE_DETAIL =
        "A troca de senha é obrigatória. Use POST /auth/change-password ou faça logout.";
    private static final String NOT_FOUND_TITLE = "Recurso não encontrado";
    private static final String NOT_FOUND_DETAIL = "Funcionário não encontrado.";
    private static final String CONFLICT_TITLE = "Conflito";
    private static final String DOMAIN = "@itau-unibanco.com.br";

    /** Campos do registro devolvidos pelo {@code GET /employees/{id}} (R003-05 CA-01). */
    private static final Set<String> EMPLOYEE_FIELDS = Set.of("id", "name", "email", "department", "role", "status");

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        TestSecurityProperties.register(registry);
    }

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Clock clock;

    private AuthFixtures fixtures;
    private AuthHttp auth;
    private EmployeeHttp http;
    private PermissionScenario scenario;

    @BeforeEach
    void setUp() {
        fixtures = new AuthFixtures(jdbc, clock, SECRETS);
        auth = new AuthHttp(rest, objectMapper, SECRETS);
        http = new EmployeeHttp(rest, objectMapper, SECRETS);
        scenario = new PermissionScenario(fixtures, auth);
        // Login de todos os atores antes de qualquer fotografia do banco: o login grava sessão e atualiza a conta
        for (Actor actor : Actor.values()) {
            scenario.bearer(actor);
        }
    }

    // ---- Matriz por operação (R003-17 CA-02) ----

    // R003-02 CA-01 a CA-05, R003-05 CA-01 a CA-03, R003-16 CA-01 e CA-02
    @ParameterizedTest(name = "[{index}] {0} GET {1} (inativo={2}) -> {3}")
    @CsvSource({
        "TM_T,    SELF,    false, 200",
        "TM_T,    TM_T,    false, 404",
        "TM_T,    TM_A,    false, 404",
        "TM_T,    COORD_T, false, 404",
        "TM_T,    COORD_A, false, 404",
        "TM_T,    MGR_T,   false, 404",
        "TM_T,    MGR_A,   false, 404",
        "TM_T,    ADMIN,   false, 404",
        "TM_T,    MISSING, false, 404",
        "TM_T,    INVALID, false, 404",
        "COORD_T, SELF,    false, 200",
        "COORD_T, TM_T,    false, 200",
        "COORD_T, TM_A,    false, 404",
        "COORD_T, COORD_T, false, 404",
        "COORD_T, COORD_A, false, 404",
        "COORD_T, MGR_T,   false, 404",
        "COORD_T, MGR_A,   false, 404",
        "COORD_T, ADMIN,   false, 404",
        "COORD_T, TM_T,    true,  404",
        "MGR_T,   SELF,    false, 200",
        "MGR_T,   TM_T,    false, 200",
        "MGR_T,   TM_A,    false, 200",
        "MGR_T,   COORD_T, false, 200",
        "MGR_T,   COORD_A, false, 200",
        "MGR_T,   MGR_T,   false, 200",
        "MGR_T,   MGR_A,   false, 200",
        "MGR_T,   ADMIN,   false, 404",
        "MGR_T,   TM_T,    true,  404",
        "MGR_T,   MISSING, false, 404",
        "ADMIN,   SELF,    false, 404",
        "ADMIN,   TM_T,    false, 200",
        "ADMIN,   TM_A,    false, 200",
        "ADMIN,   COORD_T, false, 200",
        "ADMIN,   COORD_A, false, 200",
        "ADMIN,   MGR_T,   false, 200",
        "ADMIN,   MGR_A,   false, 200",
        "ADMIN,   ADMIN,   false, 404",
        "ADMIN,   MGR_A,   true,  404",
        "ADMIN,   INVALID, false, 404",
    })
    void viewCellsEndToEnd(Actor actor, Target target, boolean inactive, int expected) {
        String targetId = prepare(actor, target, inactive);
        List<List<Map<String, Object>>> before = rowsOf(targetId);

        ResponseEntity<String> response = http.get(scenario.bearer(actor), targetId);

        assertThat(response.getStatusCode().value()).as("corpo: %s", response.getBody()).isEqualTo(expected);
        if (expected == 200) {
            JsonNode body = http.json(response);
            assertThat(fieldNames(body)).containsExactlyInAnyOrderElementsOf(EMPLOYEE_FIELDS);
            assertThat(body.get("id").asText()).isEqualTo(targetId);
            assertThat(body.get("status").asText()).isEqualTo("ACTIVE");
            assertThat(body.get("email").asText()).isEqualTo("pessoa.ficticia." + targetId + DOMAIN);
        } else {
            assertNotFound(response);
        }
        assertThat(rowsOf(targetId)).isEqualTo(before);
    }

    // R003-06 CA-01 a CA-06 (tabela "Criação" do R003-17)
    @ParameterizedTest(name = "[{index}] {0} cria {1} em {2} -> {3}")
    @CsvSource({
        "TM_T,    TEAM_MEMBER, Tecnologia,  403",
        "TM_T,    TEAM_MEMBER, Arquitetura, 403",
        "TM_T,    COORD,       Tecnologia,  403",
        "TM_T,    MANAGER,     Tecnologia,  403",
        "COORD_T, TEAM_MEMBER, Tecnologia,  201",
        "COORD_T, TEAM_MEMBER, Arquitetura, 403",
        "COORD_T, COORD,       Tecnologia,  403",
        "COORD_T, COORD,       Arquitetura, 403",
        "COORD_T, MANAGER,     Tecnologia,  403",
        "COORD_T, MANAGER,     Arquitetura, 403",
        "MGR_T,   TEAM_MEMBER, Tecnologia,  201",
        "MGR_T,   TEAM_MEMBER, Arquitetura, 201",
        "MGR_T,   COORD,       Tecnologia,  201",
        "MGR_T,   COORD,       Arquitetura, 201",
        "MGR_T,   MANAGER,     Tecnologia,  403",
        "MGR_T,   MANAGER,     Arquitetura, 403",
        "ADMIN,   TEAM_MEMBER, Tecnologia,  201",
        "ADMIN,   TEAM_MEMBER, Arquitetura, 201",
        "ADMIN,   COORD,       Arquitetura, 201",
        "ADMIN,   MANAGER,     Tecnologia,  201",
        "ADMIN,   MANAGER,     Arquitetura, 201",
        "TM_T,    ADMIN,       Tecnologia,  400",
        "COORD_T, ADMIN,       Tecnologia,  400",
        "MGR_T,   ADMIN,       Tecnologia,  400",
        "ADMIN,   ADMIN,       Tecnologia,  400",
    })
    void createCellsEndToEnd(Actor actor, String role, String department, int expected) {
        String email = "criacao." + suffix() + DOMAIN;

        ResponseEntity<String> response = http.create(scenario.bearer(actor), "Pessoa Criada", email, department,
            role);

        assertThat(response.getStatusCode().value()).as("corpo: %s", safe(response)).isEqualTo(expected);
        int saved = jdbc.queryForObject("SELECT count(*) FROM employees WHERE email = ?", Integer.class, email);
        if (expected == 201) {
            JsonNode body = http.json(response);
            assertThat(body.get("role").asText()).isEqualTo(role);
            assertThat(body.get("department").asText()).isEqualTo(department);
            assertThat(saved).isEqualTo(1);
            assertThat(fixtures.accountCount(body.get("id").asText())).isEqualTo(1);
        } else {
            if (expected == 403) {
                assertPolicyForbidden(response);
            } else {
                assertThat(http.json(response).get("title").asText()).isEqualTo("Requisição inválida");
            }
            assertThat(saved).as("nada gravado").isZero();
        }
    }

    /**
     * R003-08 a R003-10 (permissões por campo). {@code value}: {@code NEW} = valor novo e válido; {@code SAME} =
     * valor atual (Dúvida 4); {@code OTHER} = o outro departamento do alvo; cargos literais.
     */
    @ParameterizedTest(name = "[{index}] {0} PATCH {1} (inativo={2}) {3}={4} -> {5}")
    @CsvSource({
        "TM_T,    SELF,    false, name,       NEW,         403",
        "TM_T,    SELF,    false, email,      NEW,         403",
        "TM_T,    SELF,    false, department, OTHER,       403",
        "TM_T,    SELF,    false, role,       COORD,       403",
        "TM_T,    SELF,    false, name,       SAME,        403",
        "TM_T,    TM_T,    false, name,       NEW,         404",
        "TM_T,    TM_A,    false, name,       NEW,         404",
        "TM_T,    MGR_A,   false, name,       NEW,         404",
        "TM_T,    ADMIN,   false, name,       NEW,         404",
        "COORD_T, SELF,    false, name,       NEW,         200",
        "COORD_T, SELF,    false, email,      NEW,         200",
        "COORD_T, SELF,    false, department, OTHER,       403",
        "COORD_T, SELF,    false, role,       TEAM_MEMBER, 403",
        "COORD_T, SELF,    false, name,       SAME,        200",
        "COORD_T, TM_T,    false, name,       NEW,         200",
        "COORD_T, TM_T,    false, email,      NEW,         200",
        "COORD_T, TM_T,    false, department, OTHER,       403",
        "COORD_T, TM_T,    false, role,       COORD,       403",
        "COORD_T, TM_A,    false, name,       NEW,         404",
        "COORD_T, TM_A,    false, name,       SAME,        404",
        "COORD_T, COORD_T, false, name,       NEW,         404",
        "COORD_T, COORD_A, false, name,       NEW,         404",
        "COORD_T, MGR_T,   false, name,       NEW,         404",
        "COORD_T, TM_T,    true,  name,       NEW,         404",
        "MGR_T,   SELF,    false, name,       NEW,         200",
        "MGR_T,   SELF,    false, email,      NEW,         200",
        "MGR_T,   SELF,    false, department, OTHER,       200",
        "MGR_T,   SELF,    false, role,       COORD,       403",
        "MGR_T,   SELF,    false, role,       TEAM_MEMBER, 403",
        "MGR_T,   TM_T,    false, name,       NEW,         200",
        "MGR_T,   TM_T,    false, email,      NEW,         200",
        "MGR_T,   TM_T,    false, department, OTHER,       200",
        "MGR_T,   TM_T,    false, role,       COORD,       200",
        "MGR_T,   TM_T,    false, role,       MANAGER,     403",
        "MGR_T,   TM_A,    false, name,       NEW,         200",
        "MGR_T,   COORD_T, false, department, OTHER,       200",
        "MGR_T,   COORD_A, false, role,       TEAM_MEMBER, 200",
        "MGR_T,   COORD_A, false, role,       MANAGER,     403",
        "MGR_T,   MGR_T,   false, name,       NEW,         403",
        "MGR_T,   MGR_A,   false, name,       NEW,         403",
        "MGR_T,   MGR_A,   false, email,      NEW,         403",
        "MGR_T,   MGR_A,   false, department, OTHER,       403",
        "MGR_T,   MGR_A,   false, role,       COORD,       403",
        "MGR_T,   MGR_A,   false, name,       SAME,        403",
        "MGR_T,   ADMIN,   false, name,       NEW,         404",
        "MGR_T,   TM_A,    true,  name,       NEW,         404",
        "ADMIN,   SELF,    false, name,       NEW,         404",
        "ADMIN,   TM_T,    false, role,       MANAGER,     200",
        "ADMIN,   TM_T,    false, department, OTHER,       200",
        "ADMIN,   COORD_A, false, email,      NEW,         200",
        "ADMIN,   MGR_A,   false, name,       NEW,         200",
        "ADMIN,   MGR_A,   false, department, OTHER,       200",
        "ADMIN,   MGR_A,   false, role,       COORD,       200",
        "ADMIN,   MGR_T,   false, role,       TEAM_MEMBER, 200",
        "ADMIN,   MGR_A,   true,  name,       NEW,         404",
        "ADMIN,   ADMIN,   false, name,       NEW,         404",
    })
    void updateCellsEndToEnd(Actor actor, Target target, boolean inactive, String field, String value,
                             int expected) {
        String targetId = prepare(actor, target, inactive);
        Map<String, Object> current = jdbc.queryForList("SELECT * FROM employees WHERE id = ?", targetId)
            .stream().findFirst().orElse(Map.of());
        String newValue = switch (value) {
            case "NEW" -> "email".equals(field) ? "alterado." + suffix() + DOMAIN : "Nome Alterado " + letters();
            case "SAME" -> String.valueOf(current.get(field));
            case "OTHER" -> "Tecnologia".equals(current.get("department")) ? "Arquitetura" : "Tecnologia";
            default -> value;
        };
        List<List<Map<String, Object>>> before = rowsOf(targetId);

        ResponseEntity<String> response = http.patch(scenario.bearer(actor), targetId,
            object(Map.of(field, newValue)));

        assertThat(response.getStatusCode().value()).as("corpo: %s", response.getBody()).isEqualTo(expected);
        if (expected == 200) {
            Map<String, Object> after = fixtures.employeeRow(targetId);
            assertThat(after.get(field)).isEqualTo(newValue);
            assertThat(http.json(response).get(field).asText()).isEqualTo(newValue);
            for (String other : List.of("name", "email", "department", "role", "status")) {
                if (!other.equals(field)) {
                    assertThat(after.get(other)).as("só o campo enviado muda: %s", other)
                        .isEqualTo(current.get(other));
                }
            }
            long expectedVersion = (Long) current.get("version") + ("SAME".equals(value) ? 0 : 1);
            assertThat(after.get("version")).isEqualTo(expectedVersion);
        } else {
            assertStatusProblem(response, expected);
            assertThat(rowsOf(targetId)).as("nada muda").isEqualTo(before);
        }
    }

    // R003-11 CA-01 a CA-05
    @ParameterizedTest(name = "[{index}] {0} DELETE {1} (inativo={2}) -> {3}")
    @CsvSource({
        "TM_T,    SELF,    false, 403",
        "TM_T,    TM_T,    false, 404",
        "TM_T,    MGR_A,   false, 404",
        "TM_T,    ADMIN,   false, 404",
        "COORD_T, SELF,    false, 403",
        "COORD_T, TM_T,    false, 204",
        "COORD_T, TM_A,    false, 404",
        "COORD_T, COORD_T, false, 404",
        "COORD_T, COORD_A, false, 404",
        "COORD_T, MGR_A,   false, 404",
        "COORD_T, TM_T,    true,  404",
        "MGR_T,   SELF,    false, 403",
        "MGR_T,   TM_T,    false, 204",
        "MGR_T,   TM_A,    false, 204",
        "MGR_T,   COORD_T, false, 204",
        "MGR_T,   COORD_A, false, 204",
        "MGR_T,   MGR_T,   false, 403",
        "MGR_T,   MGR_A,   false, 403",
        "MGR_T,   ADMIN,   false, 404",
        "MGR_T,   COORD_A, true,  404",
        "MGR_T,   MISSING, false, 404",
        "MGR_T,   INVALID, false, 404",
        "ADMIN,   SELF,    false, 404",
        "ADMIN,   TM_T,    false, 204",
        "ADMIN,   COORD_A, false, 204",
        "ADMIN,   MGR_T,   false, 204",
        "ADMIN,   MGR_A,   false, 204",
        "ADMIN,   MGR_A,   true,  404",
    })
    void deleteCellsEndToEnd(Actor actor, Target target, boolean inactive, int expected) {
        String targetId = prepare(actor, target, inactive);
        List<List<Map<String, Object>>> before = rowsOf(targetId);

        ResponseEntity<String> response = http.delete(scenario.bearer(actor), targetId);

        assertThat(response.getStatusCode().value()).as("corpo: %s", response.getBody()).isEqualTo(expected);
        if (expected == 204) {
            assertThat(fixtures.employeeStatus(targetId)).isEqualTo("INACTIVE");
        } else {
            assertStatusProblem(response, expected);
            assertThat(rowsOf(targetId)).as("nada muda").isEqualTo(before);
        }
        // Quem chama continua com a sessão válida (inclusive quando tentou se excluir)
        assertThat(http.list(scenario.bearer(actor), "?size=1").getStatusCode().value()).isEqualTo(200);
    }

    // R003-13 CA-01, CA-04, CA-05
    @ParameterizedTest(name = "[{index}] {0} password-reset {1} (inativo={2}) -> {3}")
    @CsvSource({
        "TM_T,    SELF,    false, 403",
        "TM_T,    TM_T,    false, 404",
        "TM_T,    MGR_A,   false, 404",
        "TM_T,    ADMIN,   false, 404",
        "COORD_T, SELF,    false, 403",
        "COORD_T, TM_T,    false, 200",
        "COORD_T, TM_A,    false, 404",
        "COORD_T, COORD_T, false, 404",
        "COORD_T, COORD_A, false, 404",
        "COORD_T, MGR_A,   false, 404",
        "COORD_T, TM_T,    true,  404",
        "MGR_T,   SELF,    false, 403",
        "MGR_T,   TM_T,    false, 200",
        "MGR_T,   TM_A,    false, 200",
        "MGR_T,   COORD_T, false, 200",
        "MGR_T,   COORD_A, false, 200",
        "MGR_T,   MGR_T,   false, 403",
        "MGR_T,   MGR_A,   false, 403",
        "MGR_T,   ADMIN,   false, 404",
        "MGR_T,   COORD_A, true,  404",
        "MGR_T,   MISSING, false, 404",
        "MGR_T,   INVALID, false, 404",
        "ADMIN,   SELF,    false, 404",
        "ADMIN,   TM_T,    false, 200",
        "ADMIN,   COORD_A, false, 200",
        "ADMIN,   MGR_T,   false, 200",
        "ADMIN,   MGR_A,   false, 200",
        "ADMIN,   MGR_A,   true,  404",
    })
    void passwordResetCellsEndToEnd(Actor actor, Target target, boolean inactive, int expected) {
        String targetId = prepare(actor, target, inactive);
        List<List<Map<String, Object>>> before = rowsOf(targetId);
        String hashBefore = fixtures.accountCount(targetId) == 1 ? fixtures.passwordHash(targetId) : null;

        ResponseEntity<String> response = http.passwordReset(scenario.bearer(actor), targetId);

        assertThat(response.getStatusCode().value()).as("corpo: %s", safe(response)).isEqualTo(expected);
        if (expected == 200) {
            assertThat(http.json(response).get("id").asText()).isEqualTo(targetId);
            assertThat(http.temporaryPassword(response)).isNotBlank();
            assertThat(fixtures.passwordHash(targetId)).isNotEqualTo(hashBefore);
            assertThat(fixtures.passwordChangeRequired(targetId)).isTrue();
        } else {
            assertStatusProblem(response, expected);
            assertThat(rowsOf(targetId)).as("nada muda").isEqualTo(before);
        }
    }

    // R003-12 CA-01, CA-03 a CA-07 (alvo ativo: 404/403/409; alvo inativo: 200 se gerencia, senão 404)
    @ParameterizedTest(name = "[{index}] {0} reactivate {1} (inativo={2}) -> {3}")
    @CsvSource({
        "TM_T,    SELF,    false, 403",
        "TM_T,    TM_T,    false, 404",
        "TM_T,    MGR_A,   false, 404",
        "TM_T,    TM_T,    true,  404",
        "TM_T,    MGR_A,   true,  404",
        "COORD_T, SELF,    false, 403",
        "COORD_T, TM_T,    false, 409",
        "COORD_T, TM_A,    false, 404",
        "COORD_T, COORD_A, false, 404",
        "COORD_T, TM_T,    true,  200",
        "COORD_T, TM_A,    true,  404",
        "COORD_T, COORD_T, true,  404",
        "COORD_T, MGR_A,   true,  404",
        "MGR_T,   SELF,    false, 403",
        "MGR_T,   TM_T,    false, 409",
        "MGR_T,   COORD_A, false, 409",
        "MGR_T,   MGR_A,   false, 403",
        "MGR_T,   MGR_T,   false, 403",
        "MGR_T,   TM_T,    true,  200",
        "MGR_T,   TM_A,    true,  200",
        "MGR_T,   COORD_A, true,  200",
        "MGR_T,   MGR_A,   true,  404",
        "MGR_T,   MGR_T,   true,  404",
        "ADMIN,   SELF,    false, 404",
        "ADMIN,   TM_T,    false, 409",
        "ADMIN,   MGR_A,   false, 409",
        "ADMIN,   ADMIN,   false, 404",
        "ADMIN,   MISSING, false, 404",
        "ADMIN,   INVALID, false, 404",
        "ADMIN,   TM_T,    true,  200",
        "ADMIN,   COORD_A, true,  200",
        "ADMIN,   MGR_A,   true,  200",
    })
    void reactivateCellsEndToEnd(Actor actor, Target target, boolean inactive, int expected) {
        String targetId = prepare(actor, target, inactive);
        List<List<Map<String, Object>>> before = rowsOf(targetId);

        ResponseEntity<String> response = http.reactivate(scenario.bearer(actor), targetId);

        assertThat(response.getStatusCode().value()).as("corpo: %s", safe(response)).isEqualTo(expected);
        if (expected == 200) {
            JsonNode body = http.json(response);
            assertThat(body.get("id").asText()).isEqualTo(targetId);
            assertThat(body.get("status").asText()).isEqualTo("ACTIVE");
            assertThat(fixtures.employeeStatus(targetId)).isEqualTo("ACTIVE");
            assertThat(fixtures.passwordChangeRequired(targetId)).isTrue();
        } else {
            assertStatusProblem(response, expected);
            assertThat(rowsOf(targetId)).as("nada muda").isEqualTo(before);
        }
    }

    // ---- Casos obrigatórios do R003-22 CA-01 e critérios específicos ----

    // R003-22: COORD em outro departamento (R003-02 CA-02, R003-11 CA-04, R003-12 CA-06)
    @Test
    void coordInOtherDepartmentGets404() {
        String coord = scenario.bearer(Actor.COORD_T);
        for (Target target : List.of(Target.TM_A, Target.COORD_A, Target.MGR_A)) {
            String id = scenario.id(target);
            List<List<Map<String, Object>>> before = rowsOf(id);
            assertNotFound(http.get(coord, id));
            assertNotFound(http.patch(coord, id, "{\"name\": \"Nome Proibido\"}"));
            assertNotFound(http.delete(coord, id));
            assertNotFound(http.passwordReset(coord, id));
            assertNotFound(http.reactivate(coord, id));
            assertThat(rowsOf(id)).as("nada muda em %s", target).isEqualTo(before);
        }
        // TEAM_MEMBER inativo de outro departamento: também 404 na reativação
        String inactiveTmA = scenario.id(Target.TM_A);
        fixtures.markEmployeeInactive(inactiveTmA);
        assertNotFound(http.reactivate(coord, inactiveTmA));
        assertThat(fixtures.employeeStatus(inactiveTmA)).isEqualTo("INACTIVE");

        // Na listagem, Arquitetura fica vazia para o COORD de Tecnologia
        ResponseEntity<String> list = http.list(coord, "?department=Arquitetura");
        assertThat(http.ids(list)).isEmpty();
        assertThat(http.totalCount(list)).isZero();
    }

    // R003-22: COORD tentando criar ou promover a COORD (R003-06 CA-03, R003-09 CA-03)
    @Test
    void coordCannotCreateOrPromoteCoord() {
        String coord = scenario.bearer(Actor.COORD_T);
        for (String department : List.of("Tecnologia", "Arquitetura")) {
            String email = "novo.coord." + suffix() + DOMAIN;
            assertPolicyForbidden(http.create(coord, "Coord Proibido", email, department, "COORD"));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM employees WHERE email = ?", Integer.class, email))
                .isZero();
        }
        String tmT = scenario.id(Target.TM_T);
        List<List<Map<String, Object>>> before = rowsOf(tmT);
        assertPolicyForbidden(http.patch(coord, tmT, "{\"role\": \"COORD\"}"));
        assertThat(rowsOf(tmT)).isEqualTo(before);
        assertThat(fixtures.employeeRow(tmT).get("role")).isEqualTo("TEAM_MEMBER");
    }

    // R003-22: MANAGER tentando gerenciar outro MANAGER (R003-09 CA-01, R003-11 CA-03, R003-12 CA-05, R003-13 CA-05)
    @Test
    void managerCannotManageAnotherManager() {
        String manager = scenario.bearer(Actor.MGR_T);
        for (Target target : List.of(Target.MGR_A, Target.MGR_T)) {
            String id = scenario.id(target);
            List<List<Map<String, Object>>> before = rowsOf(id);
            assertThat(http.get(manager, id).getStatusCode().value()).as("vê %s", target).isEqualTo(200);
            assertPolicyForbidden(http.patch(manager, id, "{\"name\": \"Nome Proibido\"}"));
            assertPolicyForbidden(http.patch(manager, id, "{\"email\": \"proibido." + suffix() + DOMAIN + "\"}"));
            assertPolicyForbidden(http.patch(manager, id, "{\"department\": \"Recursos Humanos\"}"));
            assertPolicyForbidden(http.patch(manager, id, "{\"role\": \"COORD\"}"));
            assertPolicyForbidden(http.delete(manager, id));
            assertPolicyForbidden(http.passwordReset(manager, id));
            assertPolicyForbidden(http.reactivate(manager, id));
            assertThat(rowsOf(id)).as("nada muda em %s", target).isEqualTo(before);
        }
        // MANAGER inativo não é gerenciado: 404 na reativação; e o MANAGER não cria MANAGER
        String mgrA = scenario.id(Target.MGR_A);
        fixtures.markEmployeeInactive(mgrA);
        assertNotFound(http.reactivate(manager, mgrA));
        assertThat(fixtures.employeeStatus(mgrA)).isEqualTo("INACTIVE");
        assertPolicyForbidden(http.create(manager, "Manager Proibido", "novo.mgr." + suffix() + DOMAIN,
            "Tecnologia", "MANAGER"));
        // Promover COORD-T a MANAGER também é proibido ao MANAGER (R003-09 CA-04)
        String coordT = scenario.id(Target.COORD_T);
        List<List<Map<String, Object>>> coordBefore = rowsOf(coordT);
        assertPolicyForbidden(http.patch(manager, coordT, "{\"role\": \"MANAGER\"}"));
        assertThat(rowsOf(coordT)).isEqualTo(coordBefore);
    }

    // R003-22: alteração do próprio cargo (R003-09 CA-07, R003-10 CA-04)
    @Test
    void nobodyChangesOwnRole() {
        Map<Actor, List<String>> attempts = Map.of(
            Actor.TM_T, List.of("COORD", "MANAGER"),
            Actor.COORD_T, List.of("TEAM_MEMBER", "MANAGER"),
            Actor.MGR_T, List.of("TEAM_MEMBER", "COORD"));
        for (Map.Entry<Actor, List<String>> entry : attempts.entrySet()) {
            String self = scenario.id(entry.getKey());
            List<List<Map<String, Object>>> before = rowsOf(self);
            for (String role : entry.getValue()) {
                assertPolicyForbidden(http.patch(scenario.bearer(entry.getKey()), self,
                    "{\"role\": \"" + role + "\"}"));
            }
            assertThat(rowsOf(self)).as("cargo de %s intacto", entry.getKey()).isEqualTo(before);
        }
        // CA-04: o MANAGER enviando o próprio cargo atual não é mudança de cargo
        String manager = scenario.id(Actor.MGR_T);
        ResponseEntity<String> same = http.patch(scenario.bearer(Actor.MGR_T), manager,
            "{\"role\": \"MANAGER\", \"name\": \"Manager Renomeado\"}");
        assertThat(same.getStatusCode().value()).isEqualTo(200);
        assertThat(fixtures.employeeRow(manager).get("role")).isEqualTo("MANAGER");
        assertThat(fixtures.employeeRow(manager).get("name")).isEqualTo("Manager Renomeado");
        // O ADMIN não tem registro de funcionário: a própria funcional é 404 (R003-16 CA-02)
        assertNotFound(http.patch(scenario.bearer(Actor.ADMIN), scenario.id(Actor.ADMIN), "{\"role\": \"COORD\"}"));
    }

    // R003-22: autoexclusão (R003-11 CA-02)
    @Test
    void nobodyDeletesSelf() {
        for (Actor actor : List.of(Actor.TM_T, Actor.COORD_T, Actor.MGR_T)) {
            String self = scenario.id(actor);
            String bearer = scenario.bearer(actor);
            List<List<Map<String, Object>>> before = rowsOf(self);

            assertPolicyForbidden(http.delete(bearer, self));

            assertThat(rowsOf(self)).as("%s continua igual, com a sessão aberta", actor).isEqualTo(before);
            assertThat(fixtures.employeeStatus(self)).isEqualTo("ACTIVE");
            assertThat(http.get(bearer, self).getStatusCode().value()).isEqualTo(200);
        }
        String admin = scenario.bearer(Actor.ADMIN);
        assertNotFound(http.delete(admin, scenario.id(Actor.ADMIN)));
        assertThat(http.list(admin, "?size=1").getStatusCode().value()).isEqualTo(200);
    }

    // R003-22: COORD mudando o próprio departamento (R003-09 CA-06, R003-10 CA-02)
    @Test
    void coordCannotChangeOwnDepartment() {
        String coord = scenario.bearer(Actor.COORD_T);
        String self = scenario.id(Actor.COORD_T);
        List<List<Map<String, Object>>> before = rowsOf(self);

        assertPolicyForbidden(http.patch(coord, self, "{\"department\": \"Arquitetura\"}"));
        assertPolicyForbidden(http.patch(coord, self, "{\"department\": \"Recursos Humanos\"}"));
        assertThat(rowsOf(self)).isEqualTo(before);

        // Departamento igual ao atual não é mudança: só o nome muda (R003-10 CA-02)
        ResponseEntity<String> ok = http.patch(coord, self,
            "{\"name\": \"Coord Renomeado\", \"department\": \"Tecnologia\"}");
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        Map<String, Object> after = fixtures.employeeRow(self);
        assertThat(after.get("name")).isEqualTo("Coord Renomeado");
        assertThat(after.get("department")).isEqualTo("Tecnologia");

        // Contraste da seção 5: o TEAM_MEMBER também não muda; o MANAGER muda o próprio departamento
        assertPolicyForbidden(http.patch(scenario.bearer(Actor.TM_T), scenario.id(Actor.TM_T),
            "{\"department\": \"Arquitetura\"}"));
        assertThat(http.patch(scenario.bearer(Actor.MGR_T), scenario.id(Actor.MGR_T),
            "{\"department\": \"Arquitetura\"}").getStatusCode().value()).isEqualTo(200);
        assertThat(fixtures.employeeRow(scenario.id(Actor.MGR_T)).get("department")).isEqualTo("Arquitetura");
    }

    // R003-22: PATCH com um campo permitido e outro proibido (R003-10 CA-01)
    @Test
    void patchWithOneAllowedAndOneForbiddenFieldChangesNothing() {
        String coordSelf = scenario.id(Actor.COORD_T);
        List<List<Map<String, Object>>> coordBefore = rowsOf(coordSelf);
        assertPolicyForbidden(http.patch(scenario.bearer(Actor.COORD_T), coordSelf,
            "{\"name\": \"Nome Que Nao Fica\", \"department\": \"Arquitetura\"}"));
        // Nome, departamento, data de atualização e versão intactos
        assertThat(rowsOf(coordSelf)).isEqualTo(coordBefore);

        String tmT = scenario.id(Target.TM_T);
        List<List<Map<String, Object>>> tmBefore = rowsOf(tmT);
        assertPolicyForbidden(http.patch(scenario.bearer(Actor.COORD_T), tmT,
            "{\"name\": \"Nome Que Nao Fica\", \"role\": \"COORD\"}"));
        assertPolicyForbidden(http.patch(scenario.bearer(Actor.MGR_T), tmT,
            "{\"name\": \"Nome Que Nao Fica\", \"email\": \"nao.fica." + suffix() + DOMAIN
                + "\", \"role\": \"MANAGER\"}"));
        assertThat(rowsOf(tmT)).isEqualTo(tmBefore);

        String coordA = scenario.id(Target.COORD_A);
        List<List<Map<String, Object>>> coordABefore = rowsOf(coordA);
        assertPolicyForbidden(http.patch(scenario.bearer(Actor.MGR_T), coordA,
            "{\"department\": \"Tecnologia\", \"role\": \"MANAGER\"}"));
        assertThat(rowsOf(coordA)).isEqualTo(coordABefore);
    }

    // R003-03 CA-03 a CA-05
    @Test
    void forbiddenActionWithConflictReturns403Not409() {
        String usedEmail = emailOf(scenario.id(Target.MGR_A));
        String coord = scenario.bearer(Actor.COORD_T);
        String manager = scenario.bearer(Actor.MGR_T);

        // CA-04: criação proibida com e-mail já cadastrado → 403
        assertPolicyForbidden(http.create(coord, "Coord Proibido", usedEmail, "Tecnologia", "COORD"));
        assertPolicyForbidden(http.create(scenario.bearer(Actor.TM_T), "Pessoa", usedEmail, "Tecnologia",
            "TEAM_MEMBER"));
        // CA-03: PATCH proibido com e-mail em uso → 403 (MANAGER sobre MANAGER; TEAM_MEMBER sobre si)
        String mgrT = scenario.id(Target.MGR_T);
        List<List<Map<String, Object>>> mgrBefore = rowsOf(mgrT);
        assertPolicyForbidden(http.patch(manager, mgrT, "{\"email\": \"" + usedEmail + "\"}"));
        assertThat(rowsOf(mgrT)).isEqualTo(mgrBefore);
        assertPolicyForbidden(http.patch(scenario.bearer(Actor.TM_T), scenario.id(Actor.TM_T),
            "{\"email\": \"" + usedEmail + "\"}"));
        // CA-03: reativação proibida de registro ativo → 403, não 409 (R003-12 CA-04, CA-05)
        assertPolicyForbidden(http.reactivate(manager, scenario.id(Target.MGR_A)));
        assertPolicyForbidden(http.reactivate(scenario.bearer(Actor.TM_T), scenario.id(Actor.TM_T)));

        // CA-05: com a ação permitida, o e-mail em uso (inclusive de inativo) dá 409
        String tmT = scenario.id(Target.TM_T);
        List<List<Map<String, Object>>> tmBefore = rowsOf(tmT);
        assertConflict(http.patch(manager, tmT, "{\"email\": \"" + usedEmail + "\"}"));
        String inactive = scenario.id(Target.TM_A);
        fixtures.markEmployeeInactive(inactive);
        assertConflict(http.patch(manager, tmT, "{\"email\": \"" + emailOf(inactive) + "\"}"));
        assertConflict(http.create(manager, "Pessoa Duplicada", emailOf(inactive), "Tecnologia", "TEAM_MEMBER"));
        assertConflict(http.create(coord, "Pessoa Duplicada", usedEmail.toUpperCase(), "Tecnologia",
            "TEAM_MEMBER"));
        assertThat(rowsOf(tmT)).isEqualTo(tmBefore);
    }

    // R003-03 CA-01 e CA-06: 400, 403, 404 e 409 não mudam nada (funcionário, conta e sessões)
    @Test
    void errorsChangeNothing() {
        String tm = scenario.bearer(Actor.TM_T);
        String coord = scenario.bearer(Actor.COORD_T);
        String manager = scenario.bearer(Actor.MGR_T);
        String admin = scenario.bearer(Actor.ADMIN);
        String tmT = scenario.id(Target.TM_T);
        String tmA = scenario.id(Target.TM_A);
        String mgrA = scenario.id(Target.MGR_A);
        List<List<Map<String, Object>>> before = fixtures.snapshot();

        // 400 de formato: igual para alvo visível e não visível (CA-01)
        for (String body : List.of("{\"name\": ", "{}", "{\"name\": null}", "{\"status\": \"INACTIVE\"}",
            "{\"id\": \"123456789\"}", "{\"role\": \"ADMIN\"}", "{\"email\": \"fora@outro.com\"}")) {
            ResponseEntity<String> visible = http.patch(coord, tmT, body);
            ResponseEntity<String> hidden = http.patch(coord, tmA, body);
            ResponseEntity<String> missing = http.patch(coord, scenario.id(Target.MISSING), body);
            assertThat(visible.getStatusCode().value()).as("corpo %s", body).isEqualTo(400);
            assertThat(hidden.getStatusCode().value()).as("corpo %s", body).isEqualTo(400);
            assertThat(withoutInstance(hidden)).isEqualTo(withoutInstance(visible));
            assertThat(withoutInstance(missing)).isEqualTo(withoutInstance(visible));
        }
        assertThat(http.create(manager, "{\"name\": \"X\"}").getStatusCode().value()).isEqualTo(400);
        // 403
        assertPolicyForbidden(http.create(tm, "Pessoa", "nova." + suffix() + DOMAIN, "Tecnologia", "TEAM_MEMBER"));
        assertPolicyForbidden(http.patch(coord, scenario.id(Actor.COORD_T), "{\"department\": \"Arquitetura\"}"));
        assertPolicyForbidden(http.delete(manager, mgrA));
        assertPolicyForbidden(http.passwordReset(manager, mgrA));
        assertPolicyForbidden(http.passwordReset(manager, scenario.id(Actor.MGR_T)));
        assertPolicyForbidden(http.reactivate(manager, scenario.id(Actor.MGR_T)));
        // 404
        assertNotFound(http.delete(coord, tmA));
        assertNotFound(http.passwordReset(tm, tmT));
        assertNotFound(http.patch(admin, scenario.id(Target.ADMIN), "{\"name\": \"Admin Novo\"}"));
        // 409
        assertConflict(http.patch(manager, tmT, "{\"email\": \"" + emailOf(mgrA) + "\"}"));
        assertConflict(http.create(admin, "Pessoa", emailOf(tmA), "Tecnologia", "TEAM_MEMBER"));
        assertThat(http.reactivate(admin, tmT).getStatusCode().value()).isEqualTo(409);

        assertThat(fixtures.snapshot()).as("funcionários, contas, sessões e refresh tokens intactos")
            .isEqualTo(before);
    }

    // R003-16 CA-01 e CA-02: a funcional de um ADMIN é 404 em toda rota, para todo ator, e a conta não muda
    @Test
    void adminIdIsNotFoundForEveryRoute() {
        String firstAdmin = jdbc.queryForObject(
            "SELECT id FROM accounts WHERE type = 'ADMIN' ORDER BY created_at, id LIMIT 1", String.class);
        List<String> adminIds = List.of(firstAdmin, scenario.id(Target.ADMIN), scenario.id(Actor.ADMIN));
        for (String adminId : adminIds) {
            List<List<Map<String, Object>>> before = rowsOf(adminId);
            for (Actor actor : Actor.values()) {
                String bearer = scenario.bearer(actor);
                assertNotFound(http.get(bearer, adminId));
                assertNotFound(http.patch(bearer, adminId, "{\"name\": \"Admin Renomeado\"}"));
                assertNotFound(http.patch(bearer, adminId, "{\"role\": \"MANAGER\"}"));
                assertNotFound(http.delete(bearer, adminId));
                assertNotFound(http.reactivate(bearer, adminId));
                assertNotFound(http.passwordReset(bearer, adminId));
            }
            assertThat(rowsOf(adminId)).as("conta ADMIN intacta").isEqualTo(before);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM employees WHERE id = ?", Integer.class, adminId))
                .isZero();
        }
        // O ADMIN que chamou continua com a sessão válida e entra com a mesma senha
        assertThat(http.list(scenario.bearer(Actor.ADMIN), "?size=1").getStatusCode().value()).isEqualTo(200);
        auth.loginOk(scenario.account(Actor.ADMIN));
    }

    // R003-19 CA-01 e CA-02, R003-02 CA-04: 404 de não visível idêntico ao de inexistente; 403 da política distinto
    @Test
    void notVisibleAndMissingReturnIdenticalProblem() {
        String coord = scenario.bearer(Actor.COORD_T);
        String inactiveManaged = scenario.id(Target.TM_T);
        fixtures.markEmployeeInactive(inactiveManaged);
        List<String> hidden = List.of(scenario.id(Target.TM_A), scenario.id(Target.COORD_A),
            scenario.id(Target.COORD_T), scenario.id(Target.MGR_A), scenario.id(Target.ADMIN), inactiveManaged,
            PermissionScenario.INVALID_ID, "0123456789", "000000000");
        String missing = scenario.id(Target.MISSING);

        Map<String, Function<String, ResponseEntity<String>>> routes = Map.of(
            "GET", id -> http.get(coord, id),
            "PATCH", id -> http.patch(coord, id, "{\"name\": \"Nome Qualquer\"}"),
            "DELETE", id -> http.delete(coord, id),
            "password-reset", id -> http.passwordReset(coord, id));
        for (Map.Entry<String, Function<String, ResponseEntity<String>>> route : routes.entrySet()) {
            ResponseEntity<String> baseline = route.getValue().apply(missing);
            assertNotFound(baseline);
            for (String id : hidden) {
                assertIdentical(route.getKey() + " " + id, route.getValue().apply(id), baseline);
            }
        }
        // Reativação: inativo não gerenciado e ativo não visível também dão o mesmo 404
        String inactiveHidden = scenario.id(Target.COORD_A);
        fixtures.markEmployeeInactive(inactiveHidden);
        ResponseEntity<String> baseline = http.reactivate(coord, missing);
        assertNotFound(baseline);
        for (String id : List.of(inactiveHidden, scenario.id(Target.TM_A), scenario.id(Target.MGR_A),
            scenario.id(Target.ADMIN), PermissionScenario.INVALID_ID)) {
            assertIdentical("reactivate " + id, http.reactivate(coord, id), baseline);
        }

        // CA-01: o 403 da política é Problem Details com texto próprio, diferente do 403 de troca obrigatória
        ResponseEntity<String> policy = http.patch(coord, scenario.id(Actor.COORD_T),
            "{\"department\": \"Arquitetura\"}");
        assertPolicyForbidden(policy);
        TestAccount mustChange = fixtures.employee(true, "MANAGER", "Tecnologia");
        Tokens pending = auth.loginOk(mustChange);
        ResponseEntity<String> passwordChange = http.get(pending.bearer(), mustChange.id());
        assertThat(passwordChange.getStatusCode().value()).isEqualTo(403);
        assertThat(http.json(passwordChange).get("detail").asText()).isEqualTo(MUST_CHANGE_DETAIL)
            .isNotEqualTo(http.json(policy).get("detail").asText());
        // Sem dados do alvo nem detalhe da regra: só os campos padrão (instance é o caminho que o cliente pediu)
        assertThat(fieldNames(http.json(policy))).containsExactlyInAnyOrder("type", "title", "status", "detail",
            "instance");
        assertThat(withoutInstance(policy).toString()).doesNotContain(scenario.id(Actor.COORD_T))
            .doesNotContain("department").doesNotContain("Arquitetura");
    }

    // R003-15 CA-01 a CA-04, R003-01 CA-04: cargo e departamento novos valem com o token antigo
    @Test
    void roleAndDepartmentChangesApplyToExistingToken() {
        String manager = scenario.bearer(Actor.MGR_T);
        String tmT = scenario.id(Target.TM_T);
        String tmA = scenario.id(Target.TM_A);

        // CA-01: COORD-T transferido para Arquitetura passa a ver os TEAM_MEMBER de lá, com o mesmo token
        Tokens coordTokens = scenario.tokens(Actor.COORD_T);
        String coordId = scenario.id(Actor.COORD_T);
        assertThat(http.get(coordTokens.bearer(), tmT).getStatusCode().value()).isEqualTo(200);
        assertThat(http.get(coordTokens.bearer(), tmA).getStatusCode().value()).isEqualTo(404);
        assertThat(http.patch(manager, coordId, "{\"department\": \"Arquitetura\"}").getStatusCode().value())
            .isEqualTo(200);
        assertThat(http.get(coordTokens.bearer(), tmA).getStatusCode().value()).isEqualTo(200);
        assertNotFound(http.get(coordTokens.bearer(), tmT));
        assertThat(http.ids(http.list(coordTokens.bearer(), "?email=" + tmA))).containsExactly(tmA);
        assertThat(http.ids(http.list(coordTokens.bearer(), "?email=" + tmT))).isEmpty();
        ResponseEntity<String> coordList = http.list(coordTokens.bearer(), "?size=1");
        assertThat(http.totalCount(coordList)).isEqualTo(activeTeamMembersIn("Arquitetura") + 1);
        // CA-04: a sessão do transferido continua válida (Dúvida 5)
        assertThat(fixtures.revocationReasons(coordId)).containsOnlyNulls();

        // CA-02: outro COORD-T rebaixado a TEAM_MEMBER perde o alcance e a criação, com o mesmo token
        TestAccount demoted = fixtures.employee(false, "COORD", "Tecnologia", "Coord Rebaixado");
        Tokens demotedTokens = auth.loginOk(demoted);
        assertThat(http.get(demotedTokens.bearer(), tmT).getStatusCode().value()).isEqualTo(200);
        assertThat(http.patch(manager, demoted.id(), "{\"role\": \"TEAM_MEMBER\"}").getStatusCode().value())
            .isEqualTo(200);
        assertNotFound(http.get(demotedTokens.bearer(), tmT));
        String email = "rebaixado.cria." + suffix() + DOMAIN;
        assertPolicyForbidden(http.create(demotedTokens.bearer(), "Pessoa", email, "Tecnologia", "TEAM_MEMBER"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employees WHERE email = ?", Integer.class, email))
            .isZero();
        assertThat(http.get(demotedTokens.bearer(), demoted.id()).getStatusCode().value()).isEqualTo(200);
        assertThat(fixtures.revocationReasons(demoted.id())).containsOnlyNulls();

        // CA-03: TM-T promovido a COORD passa a ver os TEAM_MEMBER de Tecnologia
        Tokens tmTokens = scenario.tokens(Actor.TM_T);
        String tmSelf = scenario.id(Actor.TM_T);
        assertNotFound(http.get(tmTokens.bearer(), tmT));
        assertThat(http.patch(manager, tmSelf, "{\"role\": \"COORD\"}").getStatusCode().value()).isEqualTo(200);
        assertThat(http.get(tmTokens.bearer(), tmT).getStatusCode().value()).isEqualTo(200);
        ResponseEntity<String> promotedList = http.list(tmTokens.bearer(), "?size=1");
        assertThat(http.totalCount(promotedList)).isEqualTo(activeTeamMembersIn("Tecnologia") + 1);
        assertThat(fixtures.revocationReasons(tmSelf)).containsOnlyNulls();
    }

    // ---- apoio ----

    /** Funcional do alvo, deixando-o inativo se pedido. */
    private String prepare(Actor actor, Target target, boolean inactive) {
        if (inactive) {
            scenario.deactivate(actor, target);
        }
        return scenario.id(actor, target);
    }

    /** Linhas do funcionário, da conta e das sessões com a funcional (listas vazias se não existirem). */
    private List<List<Map<String, Object>>> rowsOf(String id) {
        List<List<Map<String, Object>>> rows = new ArrayList<>();
        rows.add(jdbc.queryForList("SELECT * FROM employees WHERE id = ?", id));
        rows.add(jdbc.queryForList("SELECT * FROM accounts WHERE id = ?", id));
        rows.add(jdbc.queryForList("SELECT * FROM sessions WHERE account_id = ? ORDER BY id", id));
        return rows;
    }

    private long activeTeamMembersIn(String department) {
        return jdbc.queryForObject("SELECT count(*) FROM employees WHERE status = 'ACTIVE' AND role = 'TEAM_MEMBER' "
            + "AND department = ?", Long.class, department);
    }

    private String emailOf(String id) {
        return jdbc.queryForObject("SELECT email FROM employees WHERE id = ?", String.class, id);
    }

    private void assertStatusProblem(ResponseEntity<String> response, int status) {
        switch (status) {
            case 403 -> assertPolicyForbidden(response);
            case 404 -> assertNotFound(response);
            case 409 -> assertConflict(response);
            default -> throw new IllegalArgumentException("status sem verificação: " + status);
        }
    }

    private void assertPolicyForbidden(ResponseEntity<String> response) {
        assertThat(response.getStatusCode().value()).as("corpo: %s", response.getBody()).isEqualTo(403);
        assertProblemJson(response);
        JsonNode body = http.json(response);
        assertThat(body.get("title").asText()).isEqualTo(FORBIDDEN_TITLE);
        assertThat(body.get("detail").asText()).isEqualTo(POLICY_FORBIDDEN_DETAIL);
    }

    private void assertNotFound(ResponseEntity<String> response) {
        assertThat(response.getStatusCode().value()).as("corpo: %s", response.getBody()).isEqualTo(404);
        assertProblemJson(response);
        JsonNode body = http.json(response);
        assertThat(body.get("title").asText()).isEqualTo(NOT_FOUND_TITLE);
        assertThat(body.get("detail").asText()).isEqualTo(NOT_FOUND_DETAIL);
    }

    private void assertConflict(ResponseEntity<String> response) {
        assertThat(response.getStatusCode().value()).as("corpo: %s", response.getBody()).isEqualTo(409);
        assertProblemJson(response);
        assertThat(http.json(response).get("title").asText()).isEqualTo(CONFLICT_TITLE);
    }

    private static void assertProblemJson(ResponseEntity<String> response) {
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .isTrue();
    }

    /**
     * Mesmo status, mesmo corpo e mesmos cabeçalhos (menos {@code Date} e {@code Content-Length}). O {@code instance} do Problem Details é o
     * caminho que o próprio cliente pediu (não revela nada sobre o alvo); por isso é comparado à parte, com o
     * caminho de cada requisição, e o restante do corpo tem de ser idêntico.
     */
    private void assertIdentical(String description, ResponseEntity<String> actual, ResponseEntity<String> expected) {
        assertThat(actual.getStatusCode()).as(description).isEqualTo(expected.getStatusCode());
        assertThat(withoutInstance(actual)).as(description).isEqualTo(withoutInstance(expected));
        assertThat(http.json(actual).path("instance").asText()).as(description).startsWith("/employees/");
        assertThat(withoutDate(actual.getHeaders())).as(description).isEqualTo(withoutDate(expected.getHeaders()));
    }

    /** Corpo do Problem Details sem o {@code instance} (o caminho pedido). */
    private JsonNode withoutInstance(ResponseEntity<String> response) {
        ObjectNode body = (ObjectNode) http.json(response).deepCopy();
        body.remove("instance");
        return body;
    }

    private static Map<String, List<String>> withoutDate(HttpHeaders headers) {
        Map<String, List<String>> copy = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        headers.forEach((name, values) -> {
            // Content-Length acompanha o tamanho do caminho ecoado em instance
            if (!HttpHeaders.DATE.equalsIgnoreCase(name) && !HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(name)) {
                copy.put(name, values);
            }
        });
        return copy;
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static String object(Map<String, String> fields) {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        fields.forEach(node::put);
        return node.toString();
    }

    /** Corpo para mensagens de asserção, sem a senha temporária de uma resposta de sucesso. */
    private static String safe(ResponseEntity<String> response) {
        return response.getStatusCode().is2xxSuccessful() ? "<omitido>" : response.getBody();
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    /** Sufixo só com letras (o nome não aceita qualquer caractere; letras sempre valem). */
    private static String letters() {
        StringBuilder text = new StringBuilder();
        for (char c : suffix().toCharArray()) {
            text.append((char) ('a' + Character.digit(c, 16)));
        }
        return text.toString();
    }
}
