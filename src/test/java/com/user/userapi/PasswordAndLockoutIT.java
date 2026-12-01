package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.support.AuthFixtures;
import com.user.userapi.support.AuthFixtures.TestAccount;
import com.user.userapi.support.AuthHttp;
import com.user.userapi.support.AuthHttp.Tokens;
import com.user.userapi.support.MutableClock;
import com.user.userapi.support.MutableClockTestConfiguration;
import com.user.userapi.support.TestSecurityProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T20: troca de senha, regras de senha, troca obrigatória e bloqueio, ponta a ponta contra a aplicação real
 * (Tomcat em porta aleatória, cadeia real do Spring Security e PostgreSQL de Testcontainers). Escrito a partir dos
 * critérios de aceite R002-16, R002-18, R002-19, R002-20, R002-24 CA-02 e R002-27.
 *
 * <p><b>Tempo:</b> {@link MutableClock} {@code @Primary}; cada teste começa às 10:00:00 de 30/11/2026 (ou o define) e
 * avança o relógio, sem {@code sleep} (R002-27 CA-02).
 *
 * <p><b>Contas:</b> até a spec 003, a API não cria contas com senha utilizável; cada teste grava as próprias contas com
 * {@link AuthFixtures} (SQL de teste, hash BCrypt calculado no teste) e, a partir daí, usa só a API.
 *
 * <p><b>Logs:</b> o teste de logs roda por último e confere a saída da classe inteira contra todos os segredos usados.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(MutableClockTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PasswordAndLockoutIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final Instant T_10_00 = MutableClockTestConfiguration.START;
    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    private static final String UNAUTHORIZED_TITLE = "Não autenticado";
    private static final String LOGIN_FAILED_DETAIL = "Funcional ou senha inválidos.";
    private static final String REFRESH_FAILED_DETAIL = "Sessão inválida ou expirada. Faça login novamente.";
    private static final String FILTER_UNAUTHORIZED_DETAIL = "Autenticação ausente, inválida ou expirada.";
    private static final String FORBIDDEN_TITLE = "Acesso negado";
    private static final String MUST_CHANGE_DETAIL =
        "A troca de senha é obrigatória. Use POST /auth/change-password ou faça logout.";
    private static final String REFRESH_MUST_CHANGE_DETAIL =
        "A troca de senha é obrigatória. Faça login novamente e troque a senha.";
    private static final String BAD_REQUEST_TITLE = "Requisição inválida";

    /** Palavras que denunciariam um aviso de bloqueio iminente (R002-20 CA-10). */
    private static final List<String> LOCK_WARNING_WORDS = List.of(
        "bloque", "Bloque", "tentativa", "Tentativa", "restante", "administrador", "15 minutos", "remaining",
        "attempt", "lock");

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
        clock.setInstant(T_10_00);
        fixtures = new AuthFixtures(jdbc, clock, SECRETS);
        http = new AuthHttp(rest, objectMapper, SECRETS);
    }

    // ---- R002-16 ----

    // R002-16 CA-01, CA-02, CA-07
    @Test
    void changePasswordRevokesAllSessions() {
        TestAccount employee = fixtures.employee(true, "COORD", "Tecnologia");
        Tokens sessionOne = http.loginOk(employee);
        Tokens sessionTwo = http.loginOk(employee);
        String oldHash = fixtures.passwordHash(employee.id());

        // CA-07: sem token ou com token inválido → 401
        assertFilterUnauthorized(http.changePassword(null, employee.password(), fixtures.newPassword()));
        assertFilterUnauthorized(http.changePassword("Bearer nao-e-um-jwt", employee.password(),
            fixtures.newPassword()));

        ResponseEntity<String> changed = http.changePassword(sessionOne.bearer(), employee.password(),
            fixtures.newPassword());

        // CA-01: 204, hash novo e troca obrigatória desligada
        assertThat(changed.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(changed.getBody()).isNull();
        assertThat(fixtures.passwordHash(employee.id())).isNotEqualTo(oldHash);
        assertThat(fixtures.passwordChangeRequired(employee.id())).isFalse();

        // CA-02: access e refresh de todas as sessões (inclusive a usada na troca) → 401
        for (Tokens tokens : List.of(sessionOne, sessionTwo)) {
            assertFilterUnauthorized(http.listEmployees(tokens.bearer()));
            assertFilterUnauthorized(http.logout(tokens.bearer()));
            assertRefreshUnauthorized(http.refresh(tokens.refreshToken()));
        }
        assertThat(fixtures.revocationReasons(employee.id()))
            .containsExactly("PASSWORD_CHANGED", "PASSWORD_CHANGED");
    }

    // R002-16 CA-03, CA-04
    @Test
    void oldPasswordFailsNewPasswordWorks() {
        TestAccount admin = fixtures.admin(false);
        Tokens tokens = http.loginOk(admin);
        String oldHash = fixtures.passwordHash(admin.id());

        // CA-04: senha atual errada → 400 no campo currentPassword, nada muda e a tentativa conta
        ResponseEntity<String> wrong = http.changePassword(tokens.bearer(), fixtures.newPassword(),
            fixtures.newPassword());
        assertBadRequestOn(wrong, "currentPassword");
        assertThat(fixtures.passwordHash(admin.id())).isEqualTo(oldHash);
        assertThat(fixtures.failedAttempts(admin.id())).isEqualTo(1);
        assertThat(http.listEmployees(tokens.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);

        String newPassword = fixtures.newPassword();
        assertThat(http.changePassword(tokens.bearer(), admin.password(), newPassword).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);
        // A troca bem-sucedida zera a contagem (R002-20 CA-05)
        assertThat(fixtures.failedAttempts(admin.id())).isZero();

        // CA-03: senha antiga → 401 uniforme; nova → 200
        assertLoginUnauthorized(http.login(admin.id(), admin.password()));
        Tokens fresh = http.loginOk(admin.id(), newPassword);
        assertThat(fresh.passwordChangeRequired()).isFalse();
        assertThat(http.listEmployees(fresh.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    // R002-16 CA-06: a troca pelo ADMIN funciona como no CA-01
    @Test
    void adminChangesPassword() {
        TestAccount admin = fixtures.admin(true);
        Tokens tokens = http.loginOk(admin);
        assertThat(tokens.passwordChangeRequired()).isTrue();
        String newPassword = fixtures.newPassword();

        assertThat(http.changePassword(tokens.bearer(), admin.password(), newPassword).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(fixtures.passwordChangeRequired(admin.id())).isFalse();
        assertFilterUnauthorized(http.listEmployees(tokens.bearer()));
        assertRefreshUnauthorized(http.refresh(tokens.refreshToken()));
        Tokens fresh = http.loginOk(admin.id(), newPassword);
        assertThat(fresh.passwordChangeRequired()).isFalse();
        assertThat(http.listEmployees(fresh.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    // ---- R002-18 ----

    // R002-18 CA-01 a CA-04; R002-16 CA-05
    @Test
    void passwordRulesEndToEnd() {
        TestAccount admin = fixtures.admin(false);
        Tokens tokens = http.loginOk(admin);
        String hash = fixtures.passwordHash(admin.id());

        // CA-01: 11 e 65 caracteres; CA-03: 37 caracteres acentuados = 74 bytes em UTF-8; emojis: 19 x 4 = 76 bytes
        for (String invalid : List.of("a".repeat(11), "a".repeat(65), "á".repeat(37),
            "😀".repeat(19))) {
            ResponseEntity<String> response = http.changePassword(tokens.bearer(), admin.password(), invalid);
            assertBadRequestOn(response, "newPassword");
            assertThat(http.errorFields(response)).doesNotContain("currentPassword");
            assertThat(fixtures.passwordHash(admin.id())).isEqualTo(hash);
        }
        // A senha atual estava certa: nenhuma tentativa contada; sessão continua valendo
        assertThat(fixtures.failedAttempts(admin.id())).isZero();

        // CA-04: nova igual à atual → 400 em newPassword, senha não muda
        assertBadRequestOn(http.changePassword(tokens.bearer(), admin.password(), admin.password()), "newPassword");
        assertThat(fixtures.passwordHash(admin.id())).isEqualTo(hash);
        assertThat(http.listEmployees(tokens.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);

        // CA-02: 12 caracteres ASCII aceita
        String twelve = "Ab1-Ficticia";
        SECRETS.add(twelve);
        assertThat(twelve).hasSize(12);
        assertThat(http.changePassword(tokens.bearer(), admin.password(), twelve).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);
        Tokens afterTwelve = http.loginOk(admin.id(), twelve);

        // CA-02: 64 caracteres ASCII aceita
        String sixtyFour = ("Senha-Ficticia-64-" + "x".repeat(64)).substring(0, 64);
        SECRETS.add(sixtyFour);
        assertThat(http.changePassword(afterTwelve.bearer(), twelve, sixtyFour).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);
        http.loginOk(admin.id(), sixtyFour);
    }

    // R002-18 CA-05
    @Test
    void storedPasswordIsBcryptHash() {
        TestAccount admin = fixtures.admin(true);
        Tokens tokens = http.loginOk(admin);
        String newPassword = fixtures.newPassword();

        assertThat(http.changePassword(tokens.bearer(), admin.password(), newPassword).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);

        String stored = fixtures.passwordHash(admin.id());
        // Calculado pela aplicação (custo 10), não pelo apoio de teste (custo 4)
        assertThat(stored).hasSize(60).matches("\\$2[aby]?\\$10\\$[./A-Za-z0-9]{53}");
        assertThat(stored).doesNotContain(newPassword).doesNotContain(admin.password());
        assertThat(new BCryptPasswordEncoder().matches(newPassword, stored)).isTrue();
        Integer plainRows = jdbc.queryForObject(
            "SELECT count(*) FROM accounts a WHERE strpos(a::text, ?) > 0", Integer.class, newPassword);
        assertThat(plainRows).isZero();
    }

    // ---- R002-19 ----

    // R002-19 CA-01 a CA-05
    @Test
    void mandatoryChangeFlow() {
        TestAccount target = fixtures.employee();
        TestAccount employee = fixtures.employee(true, "MANAGER", "Tecnologia");
        Tokens tokens = http.loginOk(employee);
        assertThat(tokens.passwordChangeRequired()).isTrue();

        // CA-01: rotas de funcionários → 403 com o texto da troca obrigatória; nada é criado nem excluído
        assertForbidden(http.listEmployees(tokens.bearer()), MUST_CHANGE_DETAIL);
        assertForbidden(http.createEmployee(tokens.bearer(), """
            {"name": "Pessoa Proibida", "email": "pessoa.proibida.e2e@itau-unibanco.com.br",
             "department": "Tecnologia", "role": "COORD"}
            """), MUST_CHANGE_DETAIL);
        assertForbidden(http.deleteEmployee(tokens.bearer(), target.id()), MUST_CHANGE_DETAIL);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employees WHERE email = ?", Integer.class,
            "pessoa.proibida.e2e@itau-unibanco.com.br")).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM employees WHERE id = ?", String.class, target.id()))
            .isEqualTo("ACTIVE");

        // CA-04: refresh → 403, sem tokens e sem girar o token (continua 403, não 401 de reutilização)
        for (int i = 0; i < 2; i++) {
            ResponseEntity<String> refresh = http.refresh(tokens.refreshToken());
            assertForbidden(refresh, REFRESH_MUST_CHANGE_DETAIL);
            assertThat(refresh.getBody()).doesNotContain("accessToken").doesNotContain("refreshToken");
        }

        // CA-02: logout funciona com troca obrigatória
        Tokens other = http.loginOk(employee);
        assertThat(http.logout(other.bearer()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // CA-05: access token expirado → novo login dá 200 e continua sujeito à troca
        clock.advance(Duration.ofMinutes(16));
        assertFilterUnauthorized(http.listEmployees(tokens.bearer()));
        Tokens again = http.loginOk(employee);
        assertThat(again.passwordChangeRequired()).isTrue();
        assertForbidden(http.listEmployees(again.bearer()), MUST_CHANGE_DETAIL);

        // CA-02: a troca de senha funciona
        String newPassword = fixtures.newPassword();
        assertThat(http.changePassword(again.bearer(), employee.password(), newPassword).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);

        // CA-03: depois da troca e de um novo login, GET /employees → 200
        Tokens fresh = http.loginOk(employee.id(), newPassword);
        assertThat(fresh.passwordChangeRequired()).isFalse();
        assertThat(http.listEmployees(fresh.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(http.refresh(fresh.refreshToken()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    // ---- R002-20 ----

    /**
     * R002-20 CA-01, CA-02, CA-03, CA-05, CA-07, CA-08: 4 erros às 09:59, 5º erro às 10:00:00 bloqueia até 10:15:00;
     * tentativas às 10:05:00 (senha certa) e 10:10:00 (errada) não são verificadas nem contadas; às 10:15:00 a senha
     * certa entra; depois, 4 erros não bloqueiam e o 5º bloqueia de novo.
     */
    @Test
    void lockoutLifecycle() {
        TestAccount admin = fixtures.admin(false);

        // CA-05: 3 erros + sucesso zeram a contagem
        clock.setInstant(at("09:50:00"));
        for (int i = 0; i < 3; i++) {
            assertLoginUnauthorized(http.login(admin.id(), fixtures.newPassword()));
        }
        assertThat(fixtures.failedAttempts(admin.id())).isEqualTo(3);
        http.loginOk(admin);
        assertThat(fixtures.failedAttempts(admin.id())).isZero();

        clock.setInstant(at("09:59:00"));
        for (int i = 0; i < 4; i++) {
            assertLoginUnauthorized(http.login(admin.id(), fixtures.newPassword()));
        }
        assertThat(fixtures.failedAttempts(admin.id())).isEqualTo(4);
        assertThat(fixtures.lockedUntil(admin.id())).isEmpty();

        // CA-01: 5º erro às 10:00:00 → 401 e bloqueio por 15 minutos a partir desse instante
        clock.setInstant(T_10_00);
        assertLoginUnauthorized(http.login(admin.id(), fixtures.newPassword()));
        assertThat(fixtures.lockedUntil(admin.id())).contains(at("10:15:00"));
        assertThat(fixtures.failedAttempts(admin.id())).isZero();
        int sessionsBefore = fixtures.sessionCount(admin.id());

        // CA-02, CA-07: senha certa às 10:05:00 e errada às 10:10:00 → 401, sem contar nem prolongar
        clock.setInstant(at("10:05:00"));
        assertLoginUnauthorized(http.login(admin.id(), admin.password()));
        clock.setInstant(at("10:10:00"));
        assertLoginUnauthorized(http.login(admin.id(), fixtures.newPassword()));
        clock.setInstant(at("10:14:59"));
        assertLoginUnauthorized(http.login(admin.id(), admin.password()));
        assertThat(fixtures.failedAttempts(admin.id())).isZero();
        assertThat(fixtures.lockedUntil(admin.id())).contains(at("10:15:00"));
        assertThat(fixtures.sessionCount(admin.id())).isEqualTo(sessionsBefore);

        // CA-03: às 10:15:00 a senha correta entra
        clock.setInstant(at("10:15:00"));
        Tokens tokens = http.loginOk(admin);
        assertThat(http.listEmployees(tokens.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fixtures.lockedUntil(admin.id())).isEmpty();

        // CA-08: 4 erros não bloqueiam; o 5º bloqueia de novo
        clock.setInstant(at("10:16:00"));
        for (int i = 0; i < 4; i++) {
            assertLoginUnauthorized(http.login(admin.id(), fixtures.newPassword()));
        }
        assertThat(fixtures.lockedUntil(admin.id())).isEmpty();
        assertThat(fixtures.failedAttempts(admin.id())).isEqualTo(4);
        assertThat(http.listEmployees(tokens.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertLoginUnauthorized(http.login(admin.id(), fixtures.newPassword()));
        assertThat(fixtures.lockedUntil(admin.id())).contains(at("10:31:00"));
        assertLoginUnauthorized(http.login(admin.id(), admin.password()));
    }

    /**
     * R002-20 CA-08 (variante do roteiro da T20): o bloqueio zera a contagem; ao fim dele, 4 erros seguidos (sem
     * login certo antes) não bloqueiam, e o login certo às 10:15:00 depois deles entra.
     */
    @Test
    void fourErrorsAfterLockEndDoNotLockAgain() {
        TestAccount admin = fixtures.admin(false);
        fixtures.lockUntil(admin.id(), at("10:15:00"));

        clock.setInstant(at("10:15:00"));
        for (int i = 0; i < 4; i++) {
            assertLoginUnauthorized(http.login(admin.id(), fixtures.newPassword()));
        }
        assertThat(fixtures.failedAttempts(admin.id())).isEqualTo(4);
        assertThat(fixtures.lockedUntil(admin.id())).isEmpty();
        http.loginOk(admin);
        assertThat(fixtures.failedAttempts(admin.id())).isZero();
    }

    // R002-20 CA-04, CA-05 (troca de senha); R002-16 CA-04
    @Test
    void changePasswordErrorsCountTowardsLock() {
        TestAccount admin = fixtures.admin(false);
        Tokens tokens = http.loginOk(admin);
        Tokens other = http.loginOk(admin);
        String hash = fixtures.passwordHash(admin.id());

        // 2 erros de login + 3 erros de senha atual na troca = 5 (CA-04)
        assertLoginUnauthorized(http.login(admin.id(), fixtures.newPassword()));
        assertLoginUnauthorized(http.login(admin.id(), fixtures.newPassword()));
        for (int i = 1; i <= 2; i++) {
            assertBadRequestOn(http.changePassword(tokens.bearer(), fixtures.newPassword(), fixtures.newPassword()),
                "currentPassword");
            assertThat(fixtures.failedAttempts(admin.id())).isEqualTo(2 + i);
        }
        assertThat(fixtures.lockedUntil(admin.id())).isEmpty();

        // 5º erro (na troca): mesmo 400, conta bloqueada e sessões revogadas
        ResponseEntity<String> fifth = http.changePassword(tokens.bearer(), fixtures.newPassword(),
            fixtures.newPassword());
        assertBadRequestOn(fifth, "currentPassword");
        assertThat(fixtures.lockedUntil(admin.id())).contains(at("10:15:00"));
        assertThat(fixtures.passwordHash(admin.id())).isEqualTo(hash);
        assertFilterUnauthorized(http.listEmployees(tokens.bearer()));
        assertFilterUnauthorized(http.listEmployees(other.bearer()));
        assertLoginUnauthorized(http.login(admin.id(), admin.password()));

        clock.setInstant(at("10:15:00"));
        http.loginOk(admin);
    }

    // R002-20 CA-05 na troca de senha: 3 erros da troca e troca bem-sucedida zeram a contagem
    @Test
    void successfulChangeResetsAttempts() {
        TestAccount admin = fixtures.admin(false);
        Tokens tokens = http.loginOk(admin);
        for (int i = 0; i < 3; i++) {
            assertBadRequestOn(http.changePassword(tokens.bearer(), fixtures.newPassword(), fixtures.newPassword()),
                "currentPassword");
        }
        assertThat(fixtures.failedAttempts(admin.id())).isEqualTo(3);
        String newPassword = fixtures.newPassword();
        assertThat(http.changePassword(tokens.bearer(), admin.password(), newPassword).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(fixtures.failedAttempts(admin.id())).isZero();

        for (int i = 0; i < 4; i++) {
            assertLoginUnauthorized(http.login(admin.id(), fixtures.newPassword()));
        }
        assertThat(fixtures.lockedUntil(admin.id())).isEmpty();
        http.loginOk(admin.id(), newPassword);
    }

    /**
     * R002-20 CA-06: tentativas erradas simultâneas na mesma conta são todas contadas. 4 simultâneas → contagem 4;
     * 5 simultâneas em outra conta → bloqueio (contagem volta a 0 e o fim do bloqueio é gravado).
     */
    @Test
    void concurrentWrongAttemptsAreAllCounted() throws Exception {
        TestAccount four = fixtures.admin(false);
        TestAccount five = fixtures.admin(false);

        assertThat(concurrentWrongLogins(four.id(), 4)).containsOnly(401);
        assertThat(fixtures.failedAttempts(four.id())).isEqualTo(4);
        assertThat(fixtures.lockedUntil(four.id())).isEmpty();

        assertThat(concurrentWrongLogins(five.id(), 5)).containsOnly(401);
        assertThat(fixtures.lockedUntil(five.id())).contains(at("10:15:00"));
        assertThat(fixtures.failedAttempts(five.id())).isZero();
        assertLoginUnauthorized(http.login(five.id(), five.password()));
    }

    // R002-20 CA-09: o bloqueio por erros de login revoga todas as sessões
    @Test
    void lockRevokesAllSessions() {
        TestAccount employee = fixtures.employee();
        Tokens sessionOne = http.loginOk(employee);
        Tokens sessionTwo = http.loginOk(employee);

        for (int i = 0; i < 5; i++) {
            assertLoginUnauthorized(http.login(employee.id(), fixtures.newPassword()));
        }

        assertThat(fixtures.revocationReasons(employee.id())).containsExactly("ACCOUNT_LOCKED", "ACCOUNT_LOCKED");
        for (Tokens tokens : List.of(sessionOne, sessionTwo)) {
            assertFilterUnauthorized(http.listEmployees(tokens.bearer()));
            assertRefreshUnauthorized(http.refresh(tokens.refreshToken()));
        }
    }

    // R002-20 CA-10: sem aviso de bloqueio iminente nem número de tentativas restantes
    @Test
    void responsesHaveNoLockWarning() {
        TestAccount admin = fixtures.admin(false);
        ResponseEntity<String> unknown = http.login(fixtures.newId(), fixtures.newPassword());
        List<ResponseEntity<String>> logins = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            logins.add(http.login(admin.id(), fixtures.newPassword()));
        }
        // 1ª a 5ª falha de login (a 4ª é a "última antes do bloqueio"; a 5ª bloqueia): todas iguais à da inexistente
        for (ResponseEntity<String> login : logins) {
            assertLoginUnauthorized(login);
            assertThat(http.json(login)).isEqualTo(http.json(unknown));
            assertNoLockWarning(login);
        }

        clock.setInstant(at("10:15:00"));
        TestAccount other = fixtures.admin(false);
        Tokens tokens = http.loginOk(other);
        List<ResponseEntity<String>> changes = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            changes.add(http.changePassword(tokens.bearer(), fixtures.newPassword(), fixtures.newPassword()));
        }
        JsonNode first = http.json(changes.get(0));
        for (ResponseEntity<String> change : changes) {
            assertBadRequestOn(change, "currentPassword");
            assertThat(http.json(change)).isEqualTo(first);
            assertNoLockWarning(change);
        }
        assertThat(fixtures.lockedUntil(other.id())).isPresent();
    }

    // ---- R002-24 CA-02 (roda por último: confere a saída da classe inteira) ----

    @Test
    @Order(Integer.MAX_VALUE)
    void logsNeverContainSecrets(CapturedOutput output) {
        TestAccount admin = fixtures.admin(true);
        Tokens tokens = http.loginOk(admin);
        http.refresh(tokens.refreshToken());
        http.changePassword(tokens.bearer(), fixtures.newPassword(), fixtures.newPassword());
        String newPassword = fixtures.newPassword();
        http.changePassword(tokens.bearer(), admin.password(), newPassword);
        Tokens fresh = http.loginOk(admin.id(), newPassword);
        http.changePassword(fresh.bearer(), newPassword, "a".repeat(11));
        for (int i = 0; i < 5; i++) {
            http.login(admin.id(), fixtures.newPassword());
        }
        SECRETS.add(TestSecurityProperties.INITIAL_ADMIN_PASSWORD);
        fixtures.registerAllStoredHashes();

        String all = output.getAll();
        assertThat(all).contains("Primeiro ADMIN criado. Funcional: ");
        assertThat(all).contains("Conta " + admin.id() + " bloqueada");
        assertThat(all).doesNotContain("Using generated security password");

        // Valores omitidos de propósito: o relatório do teste não pode mostrar segredos
        List<String> secrets = SECRETS.stream().filter(secret -> secret.length() >= 12).toList();
        assertThat(secrets).hasSizeGreaterThan(20);
        long leaked = secrets.stream().filter(all::contains).count();
        assertThat(leaked).as("quantidade de senhas, tokens ou hashes encontrados no log (valores omitidos)")
            .isZero();
    }

    // ---- apoio ----

    private static Instant at(String time) {
        return Instant.parse("2026-11-30T" + time + "Z");
    }

    /** Dispara {@code count} logins errados ao mesmo tempo (latch de largada) e devolve os status. */
    private List<Integer> concurrentWrongLogins(String id, int count) throws Exception {
        List<String> passwords = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            passwords.add(fixtures.newPassword());
        }
        ExecutorService executor = Executors.newFixedThreadPool(count);
        try {
            CountDownLatch ready = new CountDownLatch(count);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (String password : passwords) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
                    return http.login(id, password).getStatusCode().value();
                }));
            }
            assertThat(ready.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            executor.shutdownNow();
        }
    }

    private void assertProblem(ResponseEntity<String> response, HttpStatus status, String title) {
        assertThat(response.getStatusCode()).as("status (body: %s)", response.getBody()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .isTrue();
        JsonNode body = http.json(response);
        assertThat(body.get("status").asInt()).isEqualTo(status.value());
        assertThat(body.get("title").asText()).isEqualTo(title);
        assertThat(response.getBody()).doesNotContain("Exception").doesNotContain("at org.")
            .doesNotContain("accessToken").doesNotContain("refreshToken");
        if (status == HttpStatus.UNAUTHORIZED) {
            assertThat(response.getHeaders().get(HttpHeaders.WWW_AUTHENTICATE)).containsExactly("Bearer");
        }
    }

    private void assertDetail(ResponseEntity<String> response, String detail) {
        assertThat(http.json(response).get("detail").asText()).isEqualTo(detail);
    }

    private void assertLoginUnauthorized(ResponseEntity<String> response) {
        assertProblem(response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_TITLE);
        assertDetail(response, LOGIN_FAILED_DETAIL);
    }

    private void assertFilterUnauthorized(ResponseEntity<String> response) {
        assertProblem(response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_TITLE);
        assertDetail(response, FILTER_UNAUTHORIZED_DETAIL);
    }

    private void assertRefreshUnauthorized(ResponseEntity<String> response) {
        assertProblem(response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_TITLE);
        assertDetail(response, REFRESH_FAILED_DETAIL);
    }

    private void assertForbidden(ResponseEntity<String> response, String detail) {
        assertProblem(response, HttpStatus.FORBIDDEN, FORBIDDEN_TITLE);
        assertDetail(response, detail);
    }

    private void assertBadRequestOn(ResponseEntity<String> response, String field) {
        assertProblem(response, HttpStatus.BAD_REQUEST, BAD_REQUEST_TITLE);
        assertThat(http.errorFields(response)).contains(field);
    }

    private void assertNoLockWarning(ResponseEntity<String> response) {
        assertThat(LOCK_WARNING_WORDS).allSatisfy(word ->
            assertThat(response.getBody()).as("sem aviso de bloqueio").doesNotContain(word));
        // Nenhum número de tentativas nos textos (detail e mensagens dos campos)
        JsonNode body = http.json(response);
        assertThat(body.get("detail").asText()).doesNotContainPattern("[0-9]");
        body.path("errors").forEach(error -> assertThat(error.get("message").asText()).doesNotContainPattern("[0-9]"));
        assertThat(response.getHeaders().keySet()).noneMatch(name -> name.toLowerCase().contains("retry")
            || name.toLowerCase().contains("attempt") || name.toLowerCase().contains("remaining"));
    }
}
