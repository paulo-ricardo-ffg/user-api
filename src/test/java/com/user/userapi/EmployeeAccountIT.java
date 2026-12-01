package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.infrastructure.SecureRandomEmployeeIdGenerator;
import com.user.userapi.support.AuthFixtures;
import com.user.userapi.support.AuthFixtures.TestAccount;
import com.user.userapi.support.AuthHttp;
import com.user.userapi.support.AuthHttp.Tokens;
import com.user.userapi.support.TestSecurityProperties;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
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
 * T23: relação entre funcionário, conta e o ADMIN, ponta a ponta contra a aplicação real e PostgreSQL de
 * Testcontainers (R002-02 CA-01 a CA-04, R002-03 CA-01 e CA-03).
 *
 * <p>As chamadas a {@code /employees} usam uma conta ADMIN de teste sem troca obrigatória ({@link AuthFixtures}); o
 * ADMIN "de verdade" é o primeiro, criado na subida desta classe. O {@link EmployeeIdGenerator} é substituído por um
 * gerador de teste {@code @Primary} que devolve primeiro as funcionais programadas pelo teste e, depois, delega ao
 * gerador real.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(EmployeeAccountIT.ScriptedIdGeneratorConfiguration.class)
class EmployeeAccountIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final Set<String> SECRETS = ConcurrentHashMap.newKeySet();

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        TestSecurityProperties.register(registry);
    }

    /** Gerador que devolve primeiro as funcionais programadas e conta quantas foram consumidas. */
    static final class ScriptedIdGenerator implements EmployeeIdGenerator {

        private final EmployeeIdGenerator delegate = new SecureRandomEmployeeIdGenerator();
        private final ConcurrentLinkedQueue<EmployeeId> scripted = new ConcurrentLinkedQueue<>();
        private final AtomicInteger consumed = new AtomicInteger();

        void enqueue(EmployeeId id) {
            scripted.add(id);
        }

        int consumed() {
            return consumed.get();
        }

        void clear() {
            scripted.clear();
            consumed.set(0);
        }

        @Override
        public EmployeeId next() {
            EmployeeId next = scripted.poll();
            if (next == null) {
                return delegate.next();
            }
            consumed.incrementAndGet();
            return next;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ScriptedIdGeneratorConfiguration {

        @Bean
        @Primary
        ScriptedIdGenerator scriptedIdGenerator() {
            return new ScriptedIdGenerator();
        }
    }

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Clock clock;

    @Autowired
    private ScriptedIdGenerator generator;

    private AuthFixtures fixtures;
    private AuthHttp http;
    private Tokens operator;

    @BeforeEach
    void setUp() {
        generator.clear();
        fixtures = new AuthFixtures(jdbc, clock, SECRETS);
        http = new AuthHttp(rest, objectMapper, SECRETS);
        operator = http.loginOk(fixtures.admin(false));
    }

    // R002-02 CA-01, CA-02; R003-07 CA-01, CA-03, CA-05 (renomeado de
    // #everyCreatedEmployeeHasEmployeeAccountWithoutUsablePassword: a conta passa a nascer com senha temporária)
    @Test
    void everyCreatedEmployeeHasEmployeeAccountWithTemporaryPassword() {
        Map<String, String> created = new LinkedHashMap<>();
        for (String role : List.of("TEAM_MEMBER", "COORD", "MANAGER")) {
            ResponseEntity<String> response = postEmployee(
                "conta." + role.toLowerCase() + "." + suffix() + ".e2e@itau-unibanco.com.br", role);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            JsonNode body = http.json(response);
            String temporaryPassword = body.get("temporaryPassword").asText();
            SECRETS.add(temporaryPassword);
            created.put(body.get("id").asText(), temporaryPassword);
        }

        // CA-02 (R003-07 CA-05): cada cadastro gravou a conta EMPLOYEE junto, com o hash BCrypt da senha temporária
        // (nunca o texto) e troca obrigatória
        for (Map.Entry<String, String> entry : created.entrySet()) {
            String id = entry.getKey();
            String temporaryPassword = entry.getValue();
            assertThat(jdbc.queryForList(
                "SELECT type, employee_id, password_hash, password_change_required, failed_attempts, locked_until "
                    + "FROM accounts WHERE id = ?", id))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.get("type")).isEqualTo("EMPLOYEE");
                    assertThat(row.get("employee_id")).isEqualTo(id);
                    assertThat((String) row.get("password_hash")).matches("\\$2[aby]?\\$10\\$[./A-Za-z0-9]{53}")
                        .doesNotContain(temporaryPassword);
                    assertThat(row.get("password_change_required")).isEqualTo(true);
                    assertThat(row.get("failed_attempts")).isEqualTo(0);
                    assertThat(row.get("locked_until")).isNull();
                });
            // Outras senhas não permitem login: o 401 uniforme, sem sessão
            for (String password : List.of("", "Senha-Ficticia-" + UUID.randomUUID(), id)) {
                ResponseEntity<String> login = http.login(id, password);
                assertThat(login.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                assertThat(http.json(login).get("detail").asText()).isEqualTo("Funcional ou senha inválidos.");
            }
            assertThat(fixtures.sessionCount(id)).isZero();
            // R003-07 CA-03: a senha temporária permite login, sujeito à troca obrigatória (e zera as tentativas)
            Tokens tokens = http.loginOk(id, temporaryPassword);
            assertThat(tokens.passwordChangeRequired()).isTrue();
            assertThat(fixtures.failedAttempts(id)).isZero();
        }
        List<String> createdIds = new ArrayList<>(created.keySet());

        // CA-02 (ou nenhum dos dois): cadastro recusado (e-mail repetido) não deixa conta órfã
        int accountsBefore = jdbc.queryForObject("SELECT count(*) FROM accounts", Integer.class);
        String duplicated = jdbc.queryForObject("SELECT email FROM employees WHERE id = ?", String.class,
            createdIds.get(0));
        assertThat(postEmployee(duplicated, "COORD").getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM accounts", Integer.class)).isEqualTo(accountsBefore);

        // CA-01: no banco criado do zero desta classe, todo funcionário tem conta EMPLOYEE com a mesma funcional
        assertThat(jdbc.queryForObject("""
            SELECT count(*) FROM employees e
            LEFT JOIN accounts a ON a.id = e.id AND a.type = 'EMPLOYEE' AND a.employee_id = e.id
            WHERE a.id IS NULL
            """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employees", Integer.class)).isGreaterThanOrEqualTo(3);
    }

    // R002-02 CA-03: o ADMIN nunca aparece na lista nem no X-Total-Count, com qualquer combinação de filtros
    @Test
    void adminIsNeverListed() {
        String adminId = firstAdminId();
        createEmployee("listagem." + suffix(), "COORD");
        String inactive = createEmployee("listagem.inativo." + suffix(), "MANAGER");
        assertThat(http.deleteEmployee(operator.bearer(), inactive).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);

        Set<String> adminIds = Set.copyOf(jdbc.queryForList("SELECT id FROM accounts WHERE type = 'ADMIN'",
            String.class));
        assertThat(adminIds).contains(adminId).hasSizeGreaterThanOrEqualTo(2);
        List<String> queries = List.of("", "?status=ACTIVE", "?status=INACTIVE", "?name=a", "?name=admin",
            "?email=itau", "?department=Tecnologia", "?role=MANAGER", "?role=COORD&status=INACTIVE",
            "?size=100", "?status=INACTIVE&size=100", "?name=" + adminId, "?email=" + adminId);
        for (String query : queries) {
            List<String> listedIds = new ArrayList<>();
            int page = 0;
            long total;
            do {
                String separator = query.isEmpty() ? "?" : "&";
                ResponseEntity<String> response = get("/employees" + query + separator + "page=" + page
                    + (query.contains("size=") ? "" : "&size=100"));
                assertThat(response.getStatusCode()).as("GET %s", query).isEqualTo(HttpStatus.OK);
                http.json(response).forEach(item -> listedIds.add(item.get("id").asText()));
                total = Long.parseLong(response.getHeaders().getFirst("X-Total-Count"));
                page++;
            } while (listedIds.size() < total && page < 50);

            assertThat(listedIds).as("GET %s", query).doesNotContainAnyElementsOf(adminIds);
            assertThat(listedIds).as("X-Total-Count de %s", query).hasSize((int) total);
            String status = query.contains("status=INACTIVE") ? "INACTIVE" : "ACTIVE";
            assertThat(total).as("total de %s só conta funcionários", query)
                .isLessThanOrEqualTo(jdbc.queryForObject("SELECT count(*) FROM employees WHERE status = ?",
                    Long.class, status));
        }
        long allActive = jdbc.queryForObject("SELECT count(*) FROM employees WHERE status = 'ACTIVE'", Long.class);
        assertThat(get("/employees").getHeaders().getFirst("X-Total-Count")).isEqualTo(Long.toString(allActive));
    }

    // R002-02 CA-04: DELETE com a funcional do ADMIN → 404 e a conta do ADMIN não muda
    @Test
    void deleteWithAdminIdReturns404AndKeepsAdmin() {
        String adminId = firstAdminId();
        Map<String, Object> before = jdbc.queryForMap("SELECT * FROM accounts WHERE id = ?", adminId);
        int sessionsBefore = fixtures.sessionCount(adminId);

        ResponseEntity<String> response = http.deleteEmployee(operator.bearer(), adminId);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .isTrue();
        assertThat(http.json(response).get("detail").asText()).isEqualTo("Funcionário não encontrado.");
        assertThat(jdbc.queryForMap("SELECT * FROM accounts WHERE id = ?", adminId)).isEqualTo(before);
        assertThat(fixtures.sessionCount(adminId)).isEqualTo(sessionsBefore);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employees WHERE id = ?", Integer.class, adminId))
            .isZero();

        // O ADMIN continua entrando com a senha inicial (e segue sujeito à troca obrigatória)
        Tokens admin = http.loginOk(adminId, TestSecurityProperties.INITIAL_ADMIN_PASSWORD);
        assertThat(admin.passwordChangeRequired()).isTrue();

        // A funcional do ADMIN que faz a exclusão também é 404, e a sessão dele continua valendo
        String operatorId = http.jwtClaims(operator.accessToken()).get("sub").asText();
        assertThat(http.deleteEmployee(operator.bearer(), operatorId).getStatusCode())
            .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(http.listEmployees(operator.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    // R002-03 CA-01, CA-03: funcional já usada por ADMIN ou por funcionário excluído nunca é atribuída de novo
    @Test
    void generatorReturningAdminIdGetsAnotherId() {
        String adminId = firstAdminId();
        Map<String, Object> adminBefore = jdbc.queryForMap("SELECT * FROM accounts WHERE id = ?", adminId);

        // CA-01: o gerador devolve primeiro a funcional do ADMIN
        generator.enqueue(EmployeeId.of(adminId));
        String created = createEmployee("colisao.admin." + suffix(), "COORD");

        assertThat(generator.consumed()).as("o gerador de teste foi usado").isEqualTo(1);
        assertThat(created).matches("[1-9][0-9]{8}").isNotEqualTo(adminId);
        assertThat(jdbc.queryForMap("SELECT * FROM accounts WHERE id = ?", adminId)).isEqualTo(adminBefore);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employees WHERE id = ?", Integer.class, adminId))
            .isZero();

        // CA-03: funcional de funcionário excluído (e da conta de um ADMIN de teste) também não é reutilizada
        String deleted = createEmployee("colisao.excluido." + suffix(), "TEAM_MEMBER");
        assertThat(http.deleteEmployee(operator.bearer(), deleted).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        TestAccount otherAdmin = fixtures.admin(false);
        generator.clear();
        generator.enqueue(EmployeeId.of(deleted));
        generator.enqueue(EmployeeId.of(otherAdmin.id()));
        generator.enqueue(EmployeeId.of(adminId));
        String next = createEmployee("colisao.varias." + suffix(), "MANAGER");

        assertThat(generator.consumed()).isEqualTo(3);
        assertThat(next).isNotIn(deleted, otherAdmin.id(), adminId);
        assertThat(jdbc.queryForObject("SELECT status FROM employees WHERE id = ?", String.class, deleted))
            .isEqualTo("INACTIVE");
        assertThat(jdbc.queryForObject("SELECT type FROM accounts WHERE id = ?", String.class, next))
            .isEqualTo("EMPLOYEE");
    }

    // ---- apoio ----

    /** Funcional do primeiro ADMIN, criado na subida (o mais antigo; os de teste são gravados depois). */
    private String firstAdminId() {
        return jdbc.queryForObject(
            "SELECT id FROM accounts WHERE type = 'ADMIN' ORDER BY created_at, id LIMIT 1", String.class);
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private String createEmployee(String emailPrefix, String role) {
        ResponseEntity<String> response = postEmployee(emailPrefix + ".e2e@itau-unibanco.com.br", role);
        assertThat(response.getStatusCode()).as("POST (body: %s)", response.getBody()).isEqualTo(HttpStatus.CREATED);
        JsonNode body = http.json(response);
        return body.get("id").asText();
    }

    private ResponseEntity<String> postEmployee(String email, String role) {
        return http.createEmployee(operator.bearer(), """
            {"name": "Pessoa Ficticia", "email": "%s", "department": "Tecnologia", "role": "%s"}
            """.formatted(email, role));
    }

    private ResponseEntity<String> get(String uri) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, operator.bearer());
        return rest.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }
}
