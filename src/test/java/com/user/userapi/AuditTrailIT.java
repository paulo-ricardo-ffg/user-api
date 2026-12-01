package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.support.AuthFixtures;
import com.user.userapi.support.AuthFixtures.TestAccount;
import com.user.userapi.support.AuthHttp;
import com.user.userapi.support.AuthHttp.Tokens;
import com.user.userapi.support.MutableClock;
import com.user.userapi.support.MutableClockTestConfiguration;
import com.user.userapi.support.TestSecurityProperties;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T07: auditoria ponta a ponta (HTTP + PostgreSQL de Testcontainers), com atores que fazem login de verdade e relógio
 * controlável (R004-01, R004-02, R004-04 CA-01/CA-02, R004-05 CA-03, R004-06).
 *
 * <p>Os atores seguem as convenções da spec 003 ({@code TM-T}, {@code COORD-T}, {@code MGR-T}, {@code TM-A}...), criados
 * com {@link AuthFixtures} já sem troca obrigatória. Cada teste compara a auditoria antes e depois das próprias
 * requisições (o banco é compartilhado pela classe). Toda senha, token, hash e senha temporária é registrada em
 * {@code SECRETS} para a busca na auditoria e no log.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(MutableClockTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuditTrailIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Set<String> SECRETS = ConcurrentHashMap.newKeySet();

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
    private MutableClock clock;

    private AuthFixtures fixtures;
    private AuthHttp http;

    @BeforeEach
    void setUp() {
        clock.setInstant(MutableClockTestConfiguration.START);
        fixtures = new AuthFixtures(jdbc, clock, SECRETS);
        http = new AuthHttp(rest, objectMapper, SECRETS);
    }

    // ---- R004-01 ----

    // R004-01 CA-01: cada operação auditável do ADMIN grava exatamente um registro, com a ação correspondente
    @Test
    void eachAuditableOperationWritesExactlyOneRecord() {
        Tokens admin = http.loginOk(fixtures.admin(false));

        long before = auditCount();
        String id = createdId(createEmployee(admin, "Tecnologia", "TEAM_MEMBER"));
        assertNewActions(before, "EMPLOYEE_CREATED");

        before = auditCount();
        assertThat(patch(admin, id, "{\"name\": \"Nome Alterado\"}").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertNewActions(before, "EMPLOYEE_UPDATED");

        before = auditCount();
        assertThat(http.deleteEmployee(admin.bearer(), id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertNewActions(before, "EMPLOYEE_DELETED");

        before = auditCount();
        assertThat(reactivate(admin, id).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertNewActions(before, "EMPLOYEE_REACTIVATED");

        before = auditCount();
        assertThat(passwordReset(admin, id).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertNewActions(before, "EMPLOYEE_PASSWORD_RESET");

        assertThat(jdbc.queryForList("SELECT action FROM audit_records WHERE target_id = ? ORDER BY id", String.class,
            id)).containsExactly("EMPLOYEE_CREATED", "EMPLOYEE_UPDATED", "EMPLOYEE_DELETED", "EMPLOYEE_REACTIVATED",
            "EMPLOYEE_PASSWORD_RESET");
    }

    // R004-01 CA-02: COORD-T cria um TEAM_MEMBER em Tecnologia; ator COORD-T e alvo = id devolvido
    @Test
    void coordCreationRecordsActorAndReturnedId() {
        TestAccount coordT = fixtures.employee(false, "COORD", "Tecnologia");
        Tokens coord = http.loginOk(coordT);

        long before = auditCount();
        ResponseEntity<String> response = createEmployee(coord, "Tecnologia", "TEAM_MEMBER");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = createdId(response);

        assertThat(auditCount()).isEqualTo(before + 1);
        Map<String, Object> record = singleRecordOf(id);
        assertThat(record.get("actor_id")).isEqualTo(coordT.id());
        assertThat(record.get("actor_type")).isEqualTo("EMPLOYEE");
        assertThat(record.get("action")).isEqualTo("EMPLOYEE_CREATED");
        assertThat(record.get("target_id")).isEqualTo(id);
    }

    // R004-01 CA-03 (Dúvida 2 = A): autenticação, bloqueio e consultas não geram registro
    @Test
    void authenticationAndQueriesWriteNoRecord() {
        TestAccount tmT = fixtures.employee();
        TestAccount toLock = fixtures.employee();
        long before = auditCount();

        Tokens tokens = http.loginOk(tmT);
        Tokens refreshed = http.refreshOk(tokens.refreshToken());
        assertThat(http.listEmployees(refreshed.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get(refreshed, "/employees/" + tmT.id()).getStatusCode()).isEqualTo(HttpStatus.OK);
        String newPassword = fixtures.newPassword();
        assertThat(http.changePassword(refreshed.bearer(), tmT.password(), newPassword).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);
        Tokens afterChange = http.loginOk(tmT.id(), newPassword);
        assertThat(http.logout(afterChange.bearer()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        for (int i = 0; i < 5; i++) {
            http.login(toLock.id(), fixtures.newPassword());
        }
        assertThat(fixtures.lockedUntil(toLock.id())).as("a conta foi bloqueada").isPresent();

        assertThat(auditCount()).isEqualTo(before);
    }

    // ---- R004-02 ----

    // R004-02 CA-01: funcional e tipo do ator, ação, alvo e instante 10:00:00 em UTC
    @Test
    void recordHasActorTypeTargetAndUtcInstant() {
        Instant tenOClock = Instant.parse("2026-12-01T10:00:00Z");
        clock.setInstant(tenOClock);
        TestAccount mgrT = fixtures.employee(false, "MANAGER", "Tecnologia");
        TestAccount tmT = fixtures.employee();
        Tokens manager = http.loginOk(mgrT);

        assertThat(http.deleteEmployee(manager.bearer(), tmT.id()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        Map<String, Object> record = singleRecordOf(tmT.id());
        assertThat(record.get("actor_id")).isEqualTo(mgrT.id());
        assertThat(record.get("actor_type")).isEqualTo("EMPLOYEE");
        assertThat(record.get("action")).isEqualTo("EMPLOYEE_DELETED");
        assertThat(record.get("target_id")).isEqualTo(tmT.id());
        assertThat(((Timestamp) record.get("occurred_at")).toInstant()).isEqualTo(tenOClock);
        assertThat(jdbc.queryForObject(
            "SELECT to_char(occurred_at AT TIME ZONE 'UTC', 'YYYY-MM-DD HH24:MI:SS') FROM audit_records WHERE id = ?",
            String.class, record.get("id"))).isEqualTo("2026-12-01 10:00:00");
        assertThat(jdbc.queryForObject(
            "SELECT data_type FROM information_schema.columns WHERE table_name = 'audit_records' "
                + "AND column_name = 'occurred_at'", String.class)).isEqualTo("timestamp with time zone");
    }

    // R004-02 CA-02: MGR-T muda nome e departamento de TM-T (cargo igual): só NAME e DEPARTMENT, com anterior e novo
    @Test
    void patchRecordsOnlyChangedFieldsWithOldAndNew() {
        Tokens manager = http.loginOk(fixtures.employee(false, "MANAGER", "Tecnologia"));
        TestAccount tmT = fixtures.employee();

        ResponseEntity<String> response = patch(manager, tmT.id(),
            "{\"name\": \"Nome Alterado\", \"department\": \"Arquitetura\", \"role\": \"TEAM_MEMBER\"}");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> record = singleRecordOf(tmT.id());
        assertThat(record.get("action")).isEqualTo("EMPLOYEE_UPDATED");
        assertThat(changesOf(record))
            .extracting(c -> c.get("field"), c -> c.get("old_value"), c -> c.get("new_value"))
            .containsExactly(
                tuple("NAME", "Pessoa Ficticia", "Nome Alterado"),
                tuple("DEPARTMENT", "Tecnologia", "Arquitetura"));
    }

    // R004-02 CA-03: a criação registra os valores iniciais de name, email, department, role e status
    @Test
    void creationRecordsInitialValues() {
        Tokens admin = http.loginOk(fixtures.admin(false));
        String email = "inicial." + suffix() + "@" + DOMAIN;

        ResponseEntity<String> response = http.createEmployee(admin.bearer(), """
            {"name": "Pessoa Inicial", "email": "%s", "department": "Arquitetura", "role": "COORD"}
            """.formatted(email));

        String id = createdId(response);
        assertThat(changesOf(singleRecordOf(id)))
            .extracting(c -> c.get("field"), c -> c.get("old_value"), c -> c.get("new_value"))
            .containsExactly(
                tuple("NAME", null, "Pessoa Inicial"),
                tuple("EMAIL", null, email),
                tuple("DEPARTMENT", null, "Arquitetura"),
                tuple("ROLE", null, "COORD"),
                tuple("STATUS", null, "ACTIVE"));
    }

    // R004-02 CA-04: exclusão e reativação registram só STATUS, ACTIVE <-> INACTIVE
    @Test
    void deleteAndReactivateRecordStatusChange() {
        Tokens manager = http.loginOk(fixtures.employee(false, "MANAGER", "Tecnologia"));
        TestAccount tmT = fixtures.employee();

        assertThat(http.deleteEmployee(manager.bearer(), tmT.id()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(reactivate(manager, tmT.id()).getStatusCode()).isEqualTo(HttpStatus.OK);

        List<Map<String, Object>> records = recordsOf(tmT.id());
        assertThat(records).extracting(r -> r.get("action"))
            .containsExactly("EMPLOYEE_DELETED", "EMPLOYEE_REACTIVATED");
        assertThat(changesOf(records.get(0)))
            .extracting(c -> c.get("field"), c -> c.get("old_value"), c -> c.get("new_value"))
            .containsExactly(tuple("STATUS", "ACTIVE", "INACTIVE"));
        assertThat(changesOf(records.get(1)))
            .extracting(c -> c.get("field"), c -> c.get("old_value"), c -> c.get("new_value"))
            .containsExactly(tuple("STATUS", "INACTIVE", "ACTIVE"));
    }

    // R004-02 CA-05: a redefinição indica PASSWORD, sem valor algum
    @Test
    void passwordResetRecordsIndicatorWithoutValues() {
        Tokens coord = http.loginOk(fixtures.employee(false, "COORD", "Tecnologia"));
        TestAccount tmT = fixtures.employee();

        assertThat(passwordReset(coord, tmT.id()).getStatusCode()).isEqualTo(HttpStatus.OK);

        Map<String, Object> record = singleRecordOf(tmT.id());
        assertThat(record.get("action")).isEqualTo("EMPLOYEE_PASSWORD_RESET");
        assertThat(changesOf(record))
            .extracting(c -> c.get("field"), c -> c.get("old_value"), c -> c.get("new_value"))
            .containsExactly(tuple("PASSWORD", null, null));
    }

    // R004-02 CA-06: o ADMIN (que não é Employee) é registrado com a própria funcional e tipo ADMIN
    @Test
    void adminActorIsRecordedAsAdmin() {
        TestAccount adminAccount = fixtures.admin(false);
        Tokens admin = http.loginOk(adminAccount);
        TestAccount mgrA = fixtures.employee(false, "MANAGER", "Arquitetura");

        assertThat(passwordReset(admin, mgrA.id()).getStatusCode()).isEqualTo(HttpStatus.OK);

        Map<String, Object> record = singleRecordOf(mgrA.id());
        assertThat(record.get("actor_id")).isEqualTo(adminAccount.id());
        assertThat(record.get("actor_type")).isEqualTo("ADMIN");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employees WHERE id = ?", Integer.class,
            adminAccount.id())).isZero();
    }

    // ---- R004-06 ----

    // R004-06 CA-01: 404, 403, 400, 401 e 409 não geram registro
    @Test
    void deniedAndInvalidRequestsWriteNoRecord() {
        TestAccount tmTAccount = fixtures.employee();
        Tokens tmT = http.loginOk(tmTAccount);
        Tokens coordT = http.loginOk(fixtures.employee(false, "COORD", "Tecnologia"));
        Tokens admin = http.loginOk(fixtures.admin(false));
        TestAccount tmA = fixtures.employee(false, "TEAM_MEMBER", "Arquitetura");
        TestAccount other = fixtures.employee();
        String takenEmail = jdbc.queryForObject("SELECT email FROM employees WHERE id = ?", String.class,
            other.id());
        long before = auditCount();

        assertThat(http.deleteEmployee(tmT.bearer(), tmA.id()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(createEmployee(coordT, "Tecnologia", "COORD").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(patch(admin, tmA.id(), "{\"name\": \"A\"}").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(patch(admin, tmA.id(), "{}").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(patch(admin, tmA.id(), "{\"email\": \"" + takenEmail + "\"}").getStatusCode())
            .isEqualTo(HttpStatus.CONFLICT);
        assertThat(passwordReset(tmT, tmTAccount.id()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(rest.exchange("/employees/" + tmA.id(), HttpMethod.DELETE, HttpEntity.EMPTY, String.class)
            .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        assertThat(auditCount()).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_records WHERE target_id = ?", Long.class,
            tmA.id())).isZero();
    }

    // R004-06 CA-02: reativar registro já ativo (409) não grava
    @Test
    void reactivatingActiveWritesNoRecord() {
        Tokens admin = http.loginOk(fixtures.admin(false));
        TestAccount tmT = fixtures.employee();
        long before = auditCount();

        assertThat(reactivate(admin, tmT.id()).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        assertThat(auditCount()).isEqualTo(before);
    }

    // R004-06 CA-03 (Dúvida 5 = A): PATCH permitido sem mudança efetiva (200) não grava
    @Test
    void patchWithoutChangesWritesNoRecord() {
        Tokens manager = http.loginOk(fixtures.employee(false, "MANAGER", "Tecnologia"));
        TestAccount tmT = fixtures.employee();
        long before = auditCount();

        ResponseEntity<String> response = patch(manager, tmT.id(),
            "{\"name\": \"Pessoa Ficticia\", \"department\": \"Tecnologia\", \"role\": \"TEAM_MEMBER\"}");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(auditCount()).isEqualTo(before);
    }

    // ---- R004-04 ----

    // R004-04 CA-01: a senha temporária devolvida e o hash gravado não aparecem em nenhuma coluna da auditoria
    @Test
    void auditNeverContainsTemporaryPasswordOrHash() {
        Tokens admin = http.loginOk(fixtures.admin(false));
        List<String> secrets = new ArrayList<>();

        ResponseEntity<String> created = createEmployee(admin, "Tecnologia", "TEAM_MEMBER");
        String id = createdId(created);
        secrets.add(temporaryPassword(created));
        secrets.add(fixtures.passwordHash(id));
        assertThat(http.deleteEmployee(admin.bearer(), id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        ResponseEntity<String> reactivated = reactivate(admin, id);
        secrets.add(temporaryPassword(reactivated));
        secrets.add(fixtures.passwordHash(id));
        ResponseEntity<String> reset = passwordReset(admin, id);
        secrets.add(temporaryPassword(reset));
        secrets.add(fixtures.passwordHash(id));

        assertThat(recordsOf(id)).hasSize(4);
        String audit = String.join("\n", jdbc.queryForList("""
            SELECT concat_ws('|', r.id, r.occurred_at, r.actor_id, r.actor_type, r.action, r.target_id,
                             c.position, c.field, c.old_value, c.new_value)
            FROM audit_records r LEFT JOIN audit_record_changes c ON c.audit_record_id = r.id
            """, String.class));
        // Valores omitidos de propósito: o relatório do teste não pode mostrar segredos
        assertThat(secrets).hasSize(6).allSatisfy(secret -> assertThat(secret).isNotBlank());
        long leaked = secrets.stream().filter(audit::contains).count();
        assertThat(leaked).as("senhas temporárias ou hashes encontrados na auditoria (valores omitidos)").isZero();
    }

    // R004-04 CA-02 (roda por último): nenhuma senha, token ou hash usado aparece na auditoria nem no log
    @Test
    @Order(Integer.MAX_VALUE)
    void logsNeverContainSecrets(CapturedOutput output) {
        Tokens admin = http.loginOk(fixtures.admin(false));
        TestAccount tmT = fixtures.employee();
        String id = createdId(createEmployee(admin, "Tecnologia", "TEAM_MEMBER"));
        assertThat(patch(admin, id, "{\"name\": \"Nome Para Log\"}").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(http.deleteEmployee(admin.bearer(), id).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        temporaryPassword(reactivate(admin, id));
        temporaryPassword(passwordReset(admin, tmT.id()));
        fixtures.registerAllStoredHashes();
        SECRETS.add(TestSecurityProperties.INITIAL_ADMIN_PASSWORD);

        String all = output.getAll();
        String audit = String.join("\n", jdbc.queryForList(
            "SELECT concat_ws('|', r.actor_id, r.action, r.target_id, c.field, c.old_value, c.new_value) "
                + "FROM audit_records r LEFT JOIN audit_record_changes c ON c.audit_record_id = r.id",
            String.class));

        // Valores omitidos de propósito: o relatório do teste não pode mostrar segredos
        List<String> secrets = SECRETS.stream().filter(secret -> secret.length() >= 12).toList();
        assertThat(secrets).hasSizeGreaterThan(20);
        assertThat(secrets.stream().filter(all::contains).count())
            .as("senhas, tokens ou hashes encontrados no log (valores omitidos)").isZero();
        assertThat(secrets.stream().filter(audit::contains).count())
            .as("senhas, tokens ou hashes encontrados na auditoria (valores omitidos)").isZero();
    }

    // ---- R004-05 ----

    // R004-05 CA-03: não há rota de consulta da auditoria; autenticado recebe o 404 de rota inexistente
    @Test
    void auditRouteDoesNotExist() {
        Tokens admin = http.loginOk(fixtures.admin(false));
        Tokens manager = http.loginOk(fixtures.employee(false, "MANAGER", "Tecnologia"));

        for (Tokens tokens : List.of(admin, manager)) {
            for (String path : List.of("/audit", "/audits", "/audit-records", "/employees/audit")) {
                ResponseEntity<String> response = get(tokens, path);
                assertThat(response.getStatusCode()).as("GET %s", path).isEqualTo(HttpStatus.NOT_FOUND);
            }
        }
    }

    // ---- apoio ----

    private long auditCount() {
        return jdbc.queryForObject("SELECT count(*) FROM audit_records", Long.class);
    }

    /** As ações gravadas depois de {@code before} registros: exatamente as esperadas. */
    private void assertNewActions(long before, String... actions) {
        assertThat(auditCount()).isEqualTo(before + actions.length);
        assertThat(jdbc.queryForList("SELECT action FROM audit_records ORDER BY id OFFSET ?", String.class, before))
            .containsExactly(actions);
    }

    private List<Map<String, Object>> recordsOf(String targetId) {
        return jdbc.queryForList("SELECT * FROM audit_records WHERE target_id = ? ORDER BY id", targetId);
    }

    private Map<String, Object> singleRecordOf(String targetId) {
        List<Map<String, Object>> records = recordsOf(targetId);
        assertThat(records).as("registros do alvo %s", targetId).hasSize(1);
        return records.get(0);
    }

    private List<Map<String, Object>> changesOf(Map<String, Object> record) {
        return jdbc.queryForList(
            "SELECT field, old_value, new_value FROM audit_record_changes WHERE audit_record_id = ? ORDER BY position",
            record.get("id"));
    }

    private ResponseEntity<String> createEmployee(Tokens tokens, String department, String role) {
        return http.createEmployee(tokens.bearer(), """
            {"name": "Pessoa Criada", "email": "auditoria.%s@%s", "department": "%s", "role": "%s"}
            """.formatted(suffix(), DOMAIN, department, role));
    }

    private String createdId(ResponseEntity<String> response) {
        assertThat(response.getStatusCode()).as("POST (status)").isEqualTo(HttpStatus.CREATED);
        temporaryPassword(response);
        return http.json(response).get("id").asText();
    }

    /** Senha temporária da resposta, registrada como segredo. */
    private String temporaryPassword(ResponseEntity<String> response) {
        assertThat(response.getStatusCode().is2xxSuccessful()).as("resposta com senha temporária").isTrue();
        JsonNode body = http.json(response);
        String value = body.get("temporaryPassword").asText();
        SECRETS.add(value);
        return value;
    }

    private ResponseEntity<String> patch(Tokens tokens, String id, String json) {
        return rest.exchange("/employees/" + id, HttpMethod.PATCH, new HttpEntity<>(json, headers(tokens, true)),
            String.class);
    }

    private ResponseEntity<String> reactivate(Tokens tokens, String id) {
        return rest.exchange("/employees/" + id + "/reactivate", HttpMethod.POST,
            new HttpEntity<>(headers(tokens, false)), String.class);
    }

    private ResponseEntity<String> passwordReset(Tokens tokens, String id) {
        return rest.exchange("/employees/" + id + "/password-reset", HttpMethod.POST,
            new HttpEntity<>(headers(tokens, false)), String.class);
    }

    private ResponseEntity<String> get(Tokens tokens, String path) {
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(headers(tokens, false)), String.class);
    }

    private static HttpHeaders headers(Tokens tokens, boolean json) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, tokens.bearer());
        if (json) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        return headers;
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
