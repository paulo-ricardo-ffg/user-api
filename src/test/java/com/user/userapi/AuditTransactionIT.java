package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.reset;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.support.AuthFixtures;
import com.user.userapi.support.AuthFixtures.TestAccount;
import com.user.userapi.support.AuthHttp;
import com.user.userapi.support.AuthHttp.Tokens;
import com.user.userapi.support.MutableClock;
import com.user.userapi.support.MutableClockTestConfiguration;
import com.user.userapi.support.TestSecurityProperties;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T08: a auditoria e a operação são gravadas na mesma transação, ou nenhuma (R004-03, R004-14 CA-01).
 *
 * <p>Falha forçada (decisão do design 004): o teste cria no banco uma função PL/pgSQL e um gatilho
 * {@code BEFORE INSERT ON audit_records} que lançam exceção, e os remove no {@code @AfterEach}. Isso exercita o
 * adaptador real, o {@code flush} e o rollback do PostgreSQL, sem dublê no código principal.
 *
 * <p>Colisão de e-mail na gravação (R004-03 CA-03): {@link MockitoSpyBean} no {@link EmployeeRepository} faz a
 * pré-checagem de e-mail responder "livre", e a restrição única do banco recusa a gravação (409).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(MutableClockTestConfiguration.class)
class AuditTransactionIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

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

    @MockitoSpyBean
    private EmployeeRepository employeeRepository;

    private AuthFixtures fixtures;
    private AuthHttp http;

    @BeforeEach
    void setUp() {
        clock.setInstant(MutableClockTestConfiguration.START);
        fixtures = new AuthFixtures(jdbc, clock, SECRETS);
        http = new AuthHttp(rest, objectMapper, SECRETS);
    }

    @AfterEach
    void tearDown() {
        jdbc.execute("DROP TRIGGER IF EXISTS tg_audit_records_forced_failure ON audit_records");
        jdbc.execute("DROP FUNCTION IF EXISTS audit_records_forced_failure()");
        reset(employeeRepository);
    }

    private void forceAuditFailure() {
        jdbc.execute("""
            CREATE OR REPLACE FUNCTION audit_records_forced_failure() RETURNS trigger AS $$
            BEGIN
                RAISE EXCEPTION 'falha forçada da auditoria (teste)';
            END;
            $$ LANGUAGE plpgsql
            """);
        jdbc.execute("""
            CREATE TRIGGER tg_audit_records_forced_failure BEFORE INSERT ON audit_records
            FOR EACH ROW EXECUTE FUNCTION audit_records_forced_failure()
            """);
    }

    // R004-03 CA-01: falha na auditoria durante o PATCH -> resposta não 2xx, funcionário intacto, sem registro
    @Test
    void auditFailureRollsBackPatch() {
        Tokens admin = http.loginOk(fixtures.admin(false));
        TestAccount tmT = fixtures.employee();
        Map<String, Object> before = jdbc.queryForMap("SELECT * FROM employees WHERE id = ?", tmT.id());
        long auditBefore = auditCount();
        forceAuditFailure();

        ResponseEntity<String> response = patch(admin, tmT.id(),
            "{\"name\": \"Nome Que Nao Fica\", \"department\": \"Arquitetura\"}");

        assertThat(response.getStatusCode().is2xxSuccessful()).as("status %s", response.getStatusCode()).isFalse();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).doesNotContain("falha forçada");
        assertThat(jdbc.queryForMap("SELECT * FROM employees WHERE id = ?", tmT.id())).isEqualTo(before);
        assertThat(auditCount()).isEqualTo(auditBefore);
    }

    // R004-03 CA-02: falha na auditoria durante a redefinição -> senha anterior vale, sessões do alvo continuam
    @Test
    void auditFailureRollsBackPasswordReset() {
        Tokens admin = http.loginOk(fixtures.admin(false));
        TestAccount tmT = fixtures.employee();
        Tokens target = http.loginOk(tmT);
        String hashBefore = fixtures.passwordHash(tmT.id());
        long auditBefore = auditCount();
        forceAuditFailure();

        ResponseEntity<String> response = rest.exchange("/employees/" + tmT.id() + "/password-reset",
            HttpMethod.POST, new HttpEntity<>(headers(admin, false)), String.class);

        assertThat(response.getStatusCode().is2xxSuccessful()).as("status %s", response.getStatusCode()).isFalse();
        assertThat(response.getBody()).doesNotContain("temporaryPassword");
        assertThat(fixtures.passwordHash(tmT.id())).isEqualTo(hashBefore);
        assertThat(fixtures.passwordChangeRequired(tmT.id())).isFalse();
        assertThat(fixtures.revocationReasons(tmT.id())).containsOnlyNulls();
        assertThat(http.listEmployees(target.bearer()).getStatusCode()).as("sessão do alvo continua válida")
            .isEqualTo(HttpStatus.OK);
        assertThat(http.refreshOk(target.refreshToken())).isNotNull();
        assertThat(auditCount()).isEqualTo(auditBefore);

        jdbc.execute("DROP TRIGGER tg_audit_records_forced_failure ON audit_records");
        Tokens again = http.loginOk(tmT);
        assertThat(again.passwordChangeRequired()).as("a senha anterior continua valendo").isFalse();
    }

    // R004-03 CA-03: colisão de e-mail na gravação (409) não deixa registro de auditoria
    @Test
    void emailCollisionOnWriteLeavesNoRecord() {
        Tokens admin = http.loginOk(fixtures.admin(false));
        TestAccount tmT = fixtures.employee();
        TestAccount other = fixtures.employee();
        String taken = jdbc.queryForObject("SELECT email FROM employees WHERE id = ?", String.class, other.id());
        Map<String, Object> before = jdbc.queryForMap("SELECT * FROM employees WHERE id = ?", tmT.id());
        long auditBefore = auditCount();
        // A pré-checagem diz "livre"; a corrida aparece só na gravação, pela restrição única do banco.
        doReturn(false).when(employeeRepository).existsByEmail(any());

        ResponseEntity<String> response = patch(admin, tmT.id(), "{\"email\": \"" + taken + "\"}");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(jdbc.queryForMap("SELECT * FROM employees WHERE id = ?", tmT.id())).isEqualTo(before);
        assertThat(auditCount()).isEqualTo(auditBefore);
    }

    // ---- apoio ----

    private long auditCount() {
        return jdbc.queryForObject("SELECT count(*) FROM audit_records", Long.class);
    }

    private ResponseEntity<String> patch(Tokens tokens, String id, String json) {
        return rest.exchange("/employees/" + id, HttpMethod.PATCH, new HttpEntity<>(json, headers(tokens, true)),
            String.class);
    }

    private static HttpHeaders headers(Tokens tokens, boolean json) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, tokens.bearer());
        if (json) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        return headers;
    }
}
