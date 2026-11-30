package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.adapter.in.web.security.AuthenticatedUserJwtConverter;
import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.port.in.LoadAuthenticatedUserUseCase;
import com.user.userapi.application.account.port.out.AccessTokenIssuer;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import com.user.userapi.infrastructure.JwtConfiguration;
import com.user.userapi.support.AuthFixtures;
import com.user.userapi.support.AuthFixtures.TestAccount;
import com.user.userapi.support.AuthHttp;
import com.user.userapi.support.AuthHttp.Tokens;
import com.user.userapi.support.MutableClock;
import com.user.userapi.support.MutableClockTestConfiguration;
import com.user.userapi.support.TestJwtKeys;
import com.user.userapi.support.TestSecurityProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T19: fluxo de autenticação ponta a ponta, contra a aplicação real (Tomcat em porta aleatória, cadeia real do Spring
 * Security, casos de uso reais e PostgreSQL de Testcontainers). Escrito a partir dos critérios de aceite da spec 002
 * (R002-05 a R002-17, R002-22 a R002-24, R002-27).
 *
 * <p><b>Tempo:</b> o {@link MutableClock} é {@code @Primary} ({@link MutableClockTestConfiguration}); cada teste
 * começa às 10:00:00 de 30/11/2026 e avança o relógio, sem {@code sleep} (R002-27 CA-02). O mesmo relógio vale para
 * os casos de uso, a emissão e a validação do JWT.
 *
 * <p><b>Contas:</b> até a spec 003, funcionários cadastrados pela API não conseguem fazer login (conta sem senha
 * utilizável). Por isso cada teste grava as próprias contas com {@link AuthFixtures} (SQL de teste com hash BCrypt
 * calculado no teste); depois disso, tudo passa pela API.
 *
 * <p><b>Logs:</b> a captura de saída começa antes da subida do contexto desta classe; o teste de logs roda por último
 * e confere a saída da classe inteira contra todos os segredos usados (R002-24 CA-02).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(MutableClockTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthenticationFlowIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final Instant T_10_00 = MutableClockTestConfiguration.START;
    private static final Instant SESSION_END = T_10_00.plus(Duration.ofHours(4));

    private static final String UNAUTHORIZED_TITLE = "Não autenticado";
    private static final String LOGIN_FAILED_DETAIL = "Funcional ou senha inválidos.";
    private static final String REFRESH_FAILED_DETAIL = "Sessão inválida ou expirada. Faça login novamente.";
    private static final String FILTER_UNAUTHORIZED_DETAIL = "Autenticação ausente, inválida ou expirada.";

    /** Fragmentos internos que nunca podem aparecer num corpo de erro (R002-24 CA-01). */
    private static final List<String> INTERNAL_FRAGMENTS = List.of(
        "Exception", "exception", "trace", "at com.", "at org.", "java.", "org.springframework", "nimbus", "Jwt",
        "SQL", "PSQL");

    /** Senhas, tokens e hashes usados nesta classe; conferidos contra a saída capturada no último teste. */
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

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private LoadAuthenticatedUserUseCase loadAuthenticatedUser;

    @Autowired
    private AccessTokenIssuer accessTokenIssuer;

    @Autowired
    private ApplicationContext context;

    private AuthFixtures fixtures;
    private AuthHttp http;

    @BeforeEach
    void setUp() {
        clock.setInstant(T_10_00);
        fixtures = new AuthFixtures(jdbc, clock, SECRETS);
        http = new AuthHttp(rest, objectMapper, SECRETS);
    }

    // ---- R002-05, R002-07 CA-01, R002-22 CA-05, R002-23 ----

    // R002-05 CA-01, CA-02, CA-04; R002-07 CA-01; R002-22 CA-05; R002-23 CA-01
    @Test
    void loginReturnsTokensAndCreatesSession() {
        TestAccount admin = fixtures.admin(false);
        String wrong = fixtures.newPassword();
        for (int i = 0; i < 3; i++) {
            assertThat(http.login(admin.id(), wrong).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        assertThat(fixtures.failedAttempts(admin.id())).isEqualTo(3);

        ResponseEntity<String> response = http.login(admin.id(), admin.password());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        assertThat(response.getHeaders().getCacheControl()).contains("no-store");
        assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();

        Tokens tokens = http.tokens(response);
        assertThat(tokens.tokenType()).isEqualTo("Bearer");
        assertThat(tokens.expiresIn()).isEqualTo(900);
        assertThat(tokens.sessionExpiresAt()).isEqualTo(SESSION_END);
        assertThat(tokens.passwordChangeRequired()).isFalse();
        assertThat(tokens.refreshToken()).isNotBlank().isNotEqualTo(tokens.accessToken());

        // JWT assinado com algoritmo assimétrico, emissor configurado e expiração em até 15 minutos (R002-07 CA-01)
        assertThat(http.jwtHeader(tokens.accessToken()).get("alg").asText()).isEqualTo("RS256");
        JsonNode claims = http.jwtClaims(tokens.accessToken());
        assertThat(claims.get("iss").asText()).isEqualTo("user-api");
        assertThat(claims.get("sub").asText()).isEqualTo(admin.id());
        assertThat(claims.get("iat").asLong()).isEqualTo(T_10_00.getEpochSecond());
        assertThat(claims.get("exp").asLong()).isEqualTo(T_10_00.plus(Duration.ofMinutes(15)).getEpochSecond());
        String sessionId = claims.get("sid").asText();

        // Nova sessão no banco, com início no instante do login; contagem de tentativas zerada (R002-05 CA-04)
        List<Map<String, Object>> sessions = fixtures.sessions(admin.id());
        assertThat(sessions).singleElement().satisfies(row -> {
            assertThat(row.get("id")).hasToString(sessionId);
            assertThat(instant(row.get("started_at"))).isEqualTo(T_10_00);
            assertThat(instant(row.get("expires_at"))).isEqualTo(SESSION_END);
            assertThat(row.get("revoked_at")).isNull();
        });
        assertThat(fixtures.failedAttempts(admin.id())).isZero();

        // Token válido de conta sem troca obrigatória: GET /employees responde 200 (R002-22 CA-05)
        assertThat(http.listEmployees(tokens.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    // ---- R002-06 ----

    // R002-06 CA-01, CA-02, CA-04; R002-17 CA-02 (forma); R002-20 CA-02 (sem sessão)
    @Test
    void loginFailuresAreIdenticalEndToEnd() {
        TestAccount inactive = fixtures.employee();
        fixtures.markEmployeeInactive(inactive.id());
        TestAccount lockedRight = fixtures.admin(false);
        fixtures.lockUntil(lockedRight.id(), T_10_00.plus(Duration.ofMinutes(10)));
        TestAccount lockedWrong = fixtures.admin(false);
        fixtures.lockUntil(lockedWrong.id(), T_10_00.plus(Duration.ofMinutes(10)));
        TestAccount wrongPassword = fixtures.admin(false);
        TestAccount tooManyBytes = fixtures.admin(false);
        TestAccount shortPassword = fixtures.admin(false);
        TestAccount longPassword = fixtures.admin(false);

        Map<String, ResponseEntity<String>> responses = new LinkedHashMap<>();
        responses.put("funcional inexistente", http.login(fixtures.newId(), fixtures.newPassword()));
        responses.put("funcional com formato inválido", http.login("abc", fixtures.newPassword()));
        responses.put("funcional com zero à esquerda", http.login("012345678", fixtures.newPassword()));
        responses.put("funcionário inativo, senha correta", http.login(inactive.id(), inactive.password()));
        responses.put("conta bloqueada, senha correta", http.login(lockedRight.id(), lockedRight.password()));
        responses.put("conta bloqueada, senha errada", http.login(lockedWrong.id(), fixtures.newPassword()));
        responses.put("senha errada", http.login(wrongPassword.id(), fixtures.newPassword()));
        // 40 caracteres, 80 bytes em UTF-8
        responses.put("senha com mais de 72 bytes", http.login(tooManyBytes.id(), "á".repeat(40)));
        responses.put("senha com menos de 12 caracteres", http.login(shortPassword.id(), "curta"));
        responses.put("senha com mais de 64 caracteres", http.login(longPassword.id(), "x".repeat(65)));

        ResponseEntity<String> reference = responses.get("funcional inexistente");
        assertProblem(reference, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_TITLE, LOGIN_FAILED_DETAIL);
        JsonNode referenceBody = http.json(reference);

        responses.forEach((scenario, response) -> {
            assertProblem(response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_TITLE, LOGIN_FAILED_DETAIL);
            assertThat(http.json(response)).as("corpo idêntico: %s", scenario).isEqualTo(referenceBody);
            for (String header : List.of(HttpHeaders.CONTENT_TYPE, HttpHeaders.CACHE_CONTROL,
                HttpHeaders.WWW_AUTHENTICATE, HttpHeaders.SET_COOKIE)) {
                assertThat(response.getHeaders().get(header)).as("cabeçalho %s: %s", header, scenario)
                    .isEqualTo(reference.getHeaders().get(header));
            }
            assertThat(response.getBody()).as("sem tokens: %s", scenario)
                .doesNotContain("accessToken").doesNotContain("refreshToken");
        });

        // Nenhum dos casos abriu sessão (R002-20 CA-02 para a conta bloqueada com a senha correta)
        for (TestAccount account : List.of(inactive, lockedRight, lockedWrong, wrongPassword, tooManyBytes,
            shortPassword, longPassword)) {
            assertThat(fixtures.sessionCount(account.id())).isZero();
        }
    }

    // ---- R002-07 ----

    // R002-07 CA-03; R002-27 CA-02 (relógio controlável)
    @Test
    void expiredAccessTokenReturns401() {
        Tokens tokens = http.loginOk(fixtures.admin(false));

        clock.setInstant(T_10_00.plus(Duration.ofMinutes(14)).plusSeconds(59));
        assertThat(http.listEmployees(tokens.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);

        clock.setInstant(T_10_00.plus(Duration.ofMinutes(15)).plusSeconds(1));
        assertFilterUnauthorized(http.listEmployees(tokens.bearer()));
        assertFilterUnauthorized(http.logout(tokens.bearer()));
    }

    // R002-07 CA-02: refresh às 13:50:00 → expiração 14:00:00, e não 14:05:00
    @Test
    void refreshNearSessionEndCapsAccessTokenExpiry() {
        Tokens login = http.loginOk(fixtures.admin(false));

        clock.setInstant(at("13:50:00"));
        Tokens refreshed = http.refreshOk(login.refreshToken());

        assertThat(http.jwtClaims(refreshed.accessToken()).get("exp").asLong())
            .isEqualTo(SESSION_END.getEpochSecond());
        assertThat(refreshed.expiresIn()).isEqualTo(600);
        assertThat(refreshed.sessionExpiresAt()).isEqualTo(SESSION_END);

        clock.setInstant(at("13:59:59"));
        assertThat(http.listEmployees(refreshed.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
        clock.setInstant(at("14:00:01"));
        assertFilterUnauthorized(http.listEmployees(refreshed.bearer()));
    }

    // ---- R002-09 ----

    // R002-09 CA-01, CA-02
    @Test
    void refreshTokenIsOpaqueAndOnlyItsHashIsStored() throws Exception {
        TestAccount employee = fixtures.employee(false, "TEAM_MEMBER", "Tecnologia");
        Tokens first = http.loginOk(employee);
        Tokens second = http.loginOk(employee);
        String raw = first.refreshToken();

        // Opaco: 256 bits aleatórios em base64url, sem estrutura de JWT nem dados legíveis
        assertThat(raw).matches("[A-Za-z0-9_-]{43}").doesNotContain(".").doesNotContain(employee.id());
        byte[] decoded = Base64.getUrlDecoder().decode(raw);
        assertThat(decoded).hasSize(32);
        String decodedText = new String(decoded, StandardCharsets.ISO_8859_1);
        assertThat(decodedText).doesNotContain(employee.id()).doesNotContain("2026").doesNotContain("TEAM_MEMBER");
        assertThat(second.refreshToken()).isNotEqualTo(raw);

        // Só o hash (SHA-256 em hexadecimal) está gravado; o valor recebido não aparece em nenhuma coluna
        String expectedHash = HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.US_ASCII)));
        String sessionId = http.jwtClaims(first.accessToken()).get("sid").asText();
        assertThat(jdbc.queryForList(
            "SELECT token_hash FROM refresh_tokens WHERE session_id = ?::uuid", String.class, sessionId))
            .containsExactly(expectedHash);
        for (String table : List.of("refresh_tokens", "sessions", "accounts", "employees")) {
            Integer rows = jdbc.queryForObject(
                "SELECT count(*) FROM " + table + " t WHERE strpos(t::text, ?) > 0", Integer.class, raw);
            assertThat(rows).as("refresh token em texto na tabela %s", table).isZero();
            Integer accessRows = jdbc.queryForObject(
                "SELECT count(*) FROM " + table + " t WHERE strpos(t::text, ?) > 0", Integer.class,
                first.accessToken());
            assertThat(accessRows).as("access token na tabela %s", table).isZero();
        }
    }

    // ---- R002-10 ----

    // R002-10 CA-01, CA-04; R002-23 CA-01
    @Test
    void refreshRotatesTokens() {
        Tokens login = http.loginOk(fixtures.admin(false));
        String sessionId = http.jwtClaims(login.accessToken()).get("sid").asText();

        clock.advance(Duration.ofMinutes(1));
        ResponseEntity<String> response = http.refresh(login.refreshToken());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getCacheControl()).contains("no-store");
        assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
        Tokens rotated = http.tokens(response);
        assertThat(rotated.accessToken()).isNotEqualTo(login.accessToken());
        assertThat(rotated.refreshToken()).isNotEqualTo(login.refreshToken());
        assertThat(rotated.tokenType()).isEqualTo("Bearer");
        assertThat(rotated.sessionExpiresAt()).isEqualTo(SESSION_END);
        assertThat(http.jwtClaims(rotated.accessToken()).get("sid").asText()).isEqualTo(sessionId);
        assertThat(http.listEmployees(rotated.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);

        // O anterior foi invalidado (marcado como usado) e há um único token atual na sessão
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM refresh_tokens WHERE session_id = ?::uuid AND used_at IS NULL", Integer.class,
            sessionId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM refresh_tokens WHERE session_id = ?::uuid AND used_at IS NOT NULL", Integer.class,
            sessionId)).isEqualTo(1);

        // CA-04: o novo refresh token também gira, dentro do prazo da sessão
        clock.advance(Duration.ofMinutes(1));
        Tokens again = http.refreshOk(rotated.refreshToken());
        assertThat(again.refreshToken()).isNotEqualTo(rotated.refreshToken());
    }

    // R002-10 CA-02
    @Test
    void refreshRejectsUnknownRevokedOrExpired() {
        byte[] random = new byte[32];
        new java.security.SecureRandom().nextBytes(random);
        assertRefreshUnauthorized(http.refresh(Base64.getUrlEncoder().withoutPadding().encodeToString(random)));
        assertRefreshUnauthorized(http.refresh("nao-e-um-refresh-token"));
        assertRefreshUnauthorized(http.refresh(""));

        // Sessão revogada (logout)
        Tokens revoked = http.loginOk(fixtures.admin(false));
        assertThat(http.logout(revoked.bearer()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertRefreshUnauthorized(http.refresh(revoked.refreshToken()));

        // Sessão expirada (4 horas depois do login)
        Tokens expired = http.loginOk(fixtures.admin(false));
        clock.setInstant(SESSION_END);
        assertRefreshUnauthorized(http.refresh(expired.refreshToken()));
        clock.setInstant(SESSION_END.plus(Duration.ofHours(1)));
        assertRefreshUnauthorized(http.refresh(expired.refreshToken()));
    }

    // R002-10 CA-03; R002-14 (conta inativa)
    @Test
    void refreshRejectedForInactiveAccount() {
        TestAccount employee = fixtures.employee();
        Tokens tokens = http.loginOk(employee);
        assertThat(http.listEmployees(tokens.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Inativado direto no banco (sem o DELETE, que também revogaria as sessões): só a checagem da conta resta
        fixtures.markEmployeeInactive(employee.id());

        assertRefreshUnauthorized(http.refresh(tokens.refreshToken()));
        assertFilterUnauthorized(http.listEmployees(tokens.bearer()));
    }

    // ---- R002-11 ----

    // R002-11 CA-01: rotações a cada 10 minutos não estendem o prazo
    @Test
    void rotationDoesNotExtendSession() {
        Tokens current = http.loginOk(fixtures.admin(false));

        for (int minutes = 10; minutes < 240; minutes += 10) {
            clock.setInstant(T_10_00.plus(Duration.ofMinutes(minutes)));
            current = http.refreshOk(current.refreshToken());
            assertThat(current.sessionExpiresAt()).isEqualTo(SESSION_END);
        }
        assertThat(Instant.now(clock)).isEqualTo(at("13:50:00"));

        clock.setInstant(SESSION_END);
        assertRefreshUnauthorized(http.refresh(current.refreshToken()));
    }

    // R002-11 CA-02
    @Test
    void refreshOneSecondBeforeEndSucceeds() {
        Tokens login = http.loginOk(fixtures.admin(false));

        clock.setInstant(at("13:59:59"));
        Tokens refreshed = http.refreshOk(login.refreshToken());
        assertThat(refreshed.expiresIn()).isEqualTo(1);
        assertThat(http.jwtClaims(refreshed.accessToken()).get("exp").asLong())
            .isEqualTo(SESSION_END.getEpochSecond());

        clock.setInstant(SESSION_END);
        assertRefreshUnauthorized(http.refresh(refreshed.refreshToken()));
        assertFilterUnauthorized(http.listEmployees(refreshed.bearer()));
    }

    /**
     * R002-11 CA-03. Pela regra do R002-07 CA-02, a própria aplicação nunca emite access token que passe do fim da
     * sessão; para provar que a verificação no banco (R002-14) também barra esse caso, o teste emite, com o emissor
     * real da aplicação (mesma chave), um access token da mesma sessão que vence às 14:10:00.
     */
    @Test
    void accessTokenOfExpiredSessionIsRejected() {
        TestAccount admin = fixtures.admin(false);
        Tokens login = http.loginOk(admin);
        String sessionId = http.jwtClaims(login.accessToken()).get("sid").asText();
        String beyondSession = accessTokenIssuer.issue(EmployeeId.of(admin.id()),
            SessionId.parse(sessionId).orElseThrow(), at("13:55:00"), at("14:10:00"));
        SECRETS.add(beyondSession);

        clock.setInstant(at("13:59:59"));
        assertThat(http.listEmployees("Bearer " + beyondSession).getStatusCode()).isEqualTo(HttpStatus.OK);

        clock.setInstant(SESSION_END);
        assertFilterUnauthorized(http.listEmployees("Bearer " + beyondSession));
        clock.setInstant(at("14:05:00"));
        assertFilterUnauthorized(http.listEmployees("Bearer " + beyondSession));
    }

    // ---- R002-12 ----

    // R002-12 CA-01 a CA-04; R002-14 CA-02 (reutilização)
    @Test
    void reusedRefreshRevokesOnlyThatSession() {
        TestAccount admin = fixtures.admin(false);
        Tokens sessionOne = http.loginOk(admin);
        Tokens sessionTwo = http.loginOk(admin);

        clock.advance(Duration.ofMinutes(1));
        Tokens rotated = http.refreshOk(sessionOne.refreshToken());

        // CA-01: R1 já trocado → 401 e sessão revogada
        assertRefreshUnauthorized(http.refresh(sessionOne.refreshToken()));
        // CA-02: R2 também recebe 401
        assertRefreshUnauthorized(http.refresh(rotated.refreshToken()));
        // CA-03: o access token emitido com R2 recebe 401
        assertFilterUnauthorized(http.listEmployees(rotated.bearer()));
        assertFilterUnauthorized(http.listEmployees(sessionOne.bearer()));

        // CA-04: a outra sessão da mesma conta continua válida
        assertThat(http.listEmployees(sessionTwo.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(http.refresh(sessionTwo.refreshToken()).getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(fixtures.revocationReasonOf(sessionIdOf(sessionOne))).isEqualTo("REFRESH_REUSE");
        assertThat(fixtures.revocationReasonOf(sessionIdOf(sessionTwo))).isNull();
    }

    // ---- R002-15 ----

    // R002-15 CA-01 a CA-05; R002-14 CA-02 (logout)
    @Test
    void logoutRevokesOnlyThatSession() {
        TestAccount admin = fixtures.admin(false);
        Tokens sessionOne = http.loginOk(admin);
        Tokens sessionTwo = http.loginOk(admin);

        ResponseEntity<String> logout = http.logout(sessionOne.bearer());

        // CA-01
        assertThat(logout.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(logout.getBody()).isNull();
        // CA-02: o mesmo access token deixa de valer na hora, inclusive na troca de senha
        assertFilterUnauthorized(http.listEmployees(sessionOne.bearer()));
        assertFilterUnauthorized(http.changePassword(sessionOne.bearer(), admin.password(), fixtures.newPassword()));
        assertThat(fixtures.passwordChangeRequired(admin.id())).isFalse();
        // CA-03
        assertRefreshUnauthorized(http.refresh(sessionOne.refreshToken()));
        // CA-05: sem token, token inválido ou de sessão já revogada
        assertFilterUnauthorized(http.logout(sessionOne.bearer()));
        assertFilterUnauthorized(http.logout(null));
        assertFilterUnauthorized(http.logout("Bearer nao-e-um-jwt"));
        // CA-04: a outra sessão continua válida
        assertThat(http.listEmployees(sessionTwo.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(http.refresh(sessionTwo.refreshToken()).getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(fixtures.revocationReasonOf(sessionIdOf(sessionOne))).isEqualTo("LOGOUT");
        assertThat(fixtures.revocationReasonOf(sessionIdOf(sessionTwo))).isNull();
    }

    // ---- R002-14 e R002-17 ----

    // R002-14 CA-01
    @Test
    void deletedEmployeeTokenIsRejected() {
        TestAccount employee = fixtures.employee();
        Tokens employeeTokens = http.loginOk(employee);
        assertThat(http.listEmployees(employeeTokens.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
        Tokens adminTokens = http.loginOk(fixtures.admin(false));

        assertThat(http.deleteEmployee(adminTokens.bearer(), employee.id()).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);

        assertFilterUnauthorized(http.listEmployees(employeeTokens.bearer()));
        assertFilterUnauthorized(http.changePassword(employeeTokens.bearer(), employee.password(),
            fixtures.newPassword()));
        assertFilterUnauthorized(http.logout(employeeTokens.bearer()));
    }

    // R002-17 CA-01, CA-02
    @Test
    void deletingEmployeeRevokesAllSessionsAndBlocksLogin() {
        TestAccount employee = fixtures.employee();
        Tokens sessionOne = http.loginOk(employee);
        Tokens sessionTwo = http.loginOk(employee);
        Tokens adminTokens = http.loginOk(fixtures.admin(false));

        assertThat(http.deleteEmployee(adminTokens.bearer(), employee.id()).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);

        // CA-01: todas as sessões revogadas; access e refresh tokens delas recebem 401
        assertThat(fixtures.revocationReasons(employee.id()))
            .containsExactly("EMPLOYEE_DEACTIVATED", "EMPLOYEE_DEACTIVATED");
        for (Tokens tokens : List.of(sessionOne, sessionTwo)) {
            assertFilterUnauthorized(http.listEmployees(tokens.bearer()));
            assertRefreshUnauthorized(http.refresh(tokens.refreshToken()));
        }

        // CA-02: login com a senha correta recebe o 401 uniforme do R002-06
        ResponseEntity<String> login = http.login(employee.id(), employee.password());
        ResponseEntity<String> unknown = http.login(fixtures.newId(), fixtures.newPassword());
        assertProblem(login, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_TITLE, LOGIN_FAILED_DETAIL);
        assertThat(http.json(login)).isEqualTo(http.json(unknown));
        assertThat(fixtures.sessionCount(employee.id())).isEqualTo(2);
    }

    /**
     * R002-14 CA-04. O token é forjado com a chave privada de teste (a mesma da aplicação neste teste), com claims de
     * cargo, departamento e tipo que contradizem o banco. A cadeia real aceita a assinatura e lê só {@code sub} e
     * {@code sid}; o usuário autenticado é conferido com o conversor real da aplicação ligado ao caso de uso real
     * (não há rota que devolva o usuário autenticado nesta spec).
     */
    @Test
    void forgedClaimsAreIgnored() {
        TestAccount employee = fixtures.employee(false, "TEAM_MEMBER", "Arquitetura");
        Tokens tokens = http.loginOk(employee);
        String sessionId = http.jwtClaims(tokens.accessToken()).get("sid").asText();

        String forged = forgeToken(employee.id(), sessionId,
            Map.of("role", "MANAGER", "department", "Tecnologia", "type", "ADMIN", "scope", "ADMIN",
                "authorities", List.of("PASSWORD_OK", "ROLE_ADMIN")));

        assertThat(http.listEmployees("Bearer " + forged).getStatusCode()).isEqualTo(HttpStatus.OK);
        AuthenticatedUser user = authenticatedUserOf(forged);
        assertThat(user.accountId().value()).isEqualTo(employee.id());
        assertThat(user.type()).isEqualTo(AccountType.EMPLOYEE);
        assertThat(user.role()).isEqualTo(Role.TEAM_MEMBER);
        assertThat(user.department().name()).isEqualTo("Arquitetura");

        // Funcional forjada apontando para outra conta, com a sessão desta: recusado (sessão de outra conta)
        TestAccount other = fixtures.admin(false);
        String otherSubject = forgeToken(other.id(), sessionId, Map.of());
        assertFilterUnauthorized(http.listEmployees("Bearer " + otherSubject));
    }

    // R002-14 CA-03: cargo e departamento são relidos do banco a cada requisição
    @Test
    void roleAndDepartmentAreReadFromDatabase() {
        TestAccount employee = fixtures.employee(false, "TEAM_MEMBER", "Arquitetura");
        Tokens tokens = http.loginOk(employee);
        JsonNode claims = http.jwtClaims(tokens.accessToken());
        assertThat(claims.has("role")).isFalse();
        assertThat(claims.has("department")).isFalse();

        AuthenticatedUser before = authenticatedUserOf(tokens.accessToken());
        assertThat(before.role()).isEqualTo(Role.TEAM_MEMBER);
        assertThat(before.department().name()).isEqualTo("Arquitetura");

        fixtures.changeRoleAndDepartment(employee.id(), "MANAGER", "Tecnologia");

        AuthenticatedUser after = authenticatedUserOf(tokens.accessToken());
        assertThat(after.role()).isEqualTo(Role.MANAGER);
        assertThat(after.department().name()).isEqualTo("Tecnologia");
        assertThat(http.listEmployees(tokens.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    // ---- R002-22 CA-04 ----

    // R002-22 CA-04; R002-05 CA-02
    @Test
    void noSessionCookieIsEverSet() {
        TestAccount admin = fixtures.admin(false);
        TestAccount mustChange = fixtures.admin(true);
        List<ResponseEntity<String>> responses = new ArrayList<>();

        ResponseEntity<String> login = http.login(admin.id(), admin.password());
        responses.add(login);
        Tokens tokens = http.tokens(login);
        responses.add(http.login(admin.id(), fixtures.newPassword()));
        responses.add(rest.exchange("/auth/login", HttpMethod.POST, new HttpEntity<>("{", jsonHeaders()),
            String.class));
        ResponseEntity<String> refresh = http.refresh(tokens.refreshToken());
        responses.add(refresh);
        Tokens rotated = http.tokens(refresh);
        responses.add(http.refresh("desconhecido"));
        responses.add(http.listEmployees(rotated.bearer()));
        responses.add(http.listEmployees(null));
        responses.add(http.createEmployee(rotated.bearer(), """
            {"name": "Pessoa Cookie", "email": "pessoa.cookie.e2e@itau-unibanco.com.br",
             "department": "Tecnologia", "role": "COORD"}
            """));
        responses.add(rest.exchange("/inexistente", HttpMethod.GET, new HttpEntity<>(bearerHeaders(rotated)),
            String.class));
        responses.add(rest.getForEntity("/v3/api-docs", String.class));
        Tokens mustChangeTokens = http.loginOk(mustChange);
        responses.add(http.listEmployees(mustChangeTokens.bearer()));
        responses.add(http.refresh(mustChangeTokens.refreshToken()));
        responses.add(http.changePassword(rotated.bearer(), fixtures.newPassword(), fixtures.newPassword()));
        responses.add(http.logout(rotated.bearer()));
        responses.add(http.logout(rotated.bearer()));
        responses.add(http.changePassword(mustChangeTokens.bearer(), mustChange.password(), fixtures.newPassword()));

        assertThat(responses).extracting(response -> response.getStatusCode().value())
            .containsExactly(200, 401, 400, 200, 401, 200, 401, 201, 404, 200, 403, 403, 400, 204, 401, 204);
        assertThat(responses).allSatisfy(response -> {
            assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
            assertThat(response.getHeaders().toString()).doesNotContainIgnoringCase("JSESSIONID");
        });
    }

    // ---- R002-24 CA-02 (roda por último: confere a saída da classe inteira) ----

    // R002-24 CA-02; design "Autoconfiguração do Boot": sem "Using generated security password"
    @Test
    @Order(Integer.MAX_VALUE)
    void logsNeverContainSecrets(CapturedOutput output) {
        // Fluxo completo com senhas, tokens e hashes: login, refresh, falhas, troca, logout e o ADMIN da subida
        TestAccount admin = fixtures.admin(false);
        Tokens tokens = http.loginOk(admin);
        Tokens rotated = http.refreshOk(tokens.refreshToken());
        http.refresh(tokens.refreshToken());
        http.login(admin.id(), fixtures.newPassword());
        Tokens other = http.loginOk(admin);
        http.changePassword(other.bearer(), fixtures.newPassword(), fixtures.newPassword());
        http.changePassword(other.bearer(), admin.password(), fixtures.newPassword());
        http.logout(rotated.bearer());
        // A funcional do primeiro ADMIN vem do log da subida (R002-21 CA-02), como no README
        Matcher created = Pattern.compile("Primeiro ADMIN criado\\. Funcional: ([1-9][0-9]{8})\\.")
            .matcher(output.getAll());
        assertThat(created.find()).as("log da criação do primeiro ADMIN capturado").isTrue();
        String firstAdminId = created.group(1);
        SECRETS.add(TestSecurityProperties.INITIAL_ADMIN_PASSWORD);
        http.loginOk(firstAdminId, TestSecurityProperties.INITIAL_ADMIN_PASSWORD);
        for (int i = 0; i < 5; i++) {
            http.login(admin.id(), fixtures.newPassword());
        }
        fixtures.registerAllStoredHashes();

        String all = output.getAll();

        // A captura pegou a subida desta classe (prova de que a verificação abaixo não é vazia)
        assertThat(all).contains("Primeiro ADMIN criado. Funcional: " + firstAdminId);
        assertThat(all).doesNotContain("Using generated security password");
        assertThat(context.getBeanNamesForType(UserDetailsService.class)).isEmpty();

        // Valores omitidos da mensagem de falha de propósito: o relatório do teste não pode mostrar segredos.
        // Entradas curtas de teste (ex.: "curta") ficam de fora para não dar falso positivo com palavras comuns;
        // toda senha válida tem pelo menos 12 caracteres, e tokens e hashes são bem maiores.
        List<String> secrets = SECRETS.stream().filter(secret -> secret.length() >= 12).toList();
        assertThat(secrets).hasSizeGreaterThan(20);
        long leaked = secrets.stream().filter(all::contains).count();
        assertThat(leaked).as("quantidade de senhas, tokens ou hashes encontrados no log (valores omitidos)")
            .isZero();
    }

    // ---- apoio ----

    private String sessionIdOf(Tokens tokens) {
        return http.jwtClaims(tokens.accessToken()).get("sid").asText();
    }

    private static Instant at(String time) {
        return Instant.parse("2026-11-30T" + time + "Z");
    }

    private static Instant instant(Object value) {
        if (value instanceof Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (value instanceof OffsetDateTime offsetDateTime) {
            return offsetDateTime.toInstant();
        }
        throw new IllegalArgumentException("Tipo de data inesperado: " + value);
    }

    /** Usuário autenticado que a cadeia real montaria para o token: decoder real + conversor real + caso de uso. */
    private AuthenticatedUser authenticatedUserOf(String accessToken) {
        AuthenticatedUserJwtConverter converter = new AuthenticatedUserJwtConverter(loadAuthenticatedUser);
        return (AuthenticatedUser) converter.convert(jwtDecoder.decode(accessToken)).getPrincipal();
    }

    /** JWT RS256 assinado com a chave de teste (a mesma configurada na aplicação), com claims extras. */
    private String forgeToken(String subject, String sessionId, Map<String, Object> extraClaims) {
        Instant now = Instant.now(clock);
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
            .issuer("user-api")
            .subject(subject)
            .claim("sid", sessionId)
            .issuedAt(now)
            .expiresAt(now.plus(Duration.ofMinutes(15)));
        extraClaims.forEach(claims::claim);
        String token = JwtConfiguration.encoder(TestJwtKeys.keyPair())
            .encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims.build()))
            .getTokenValue();
        SECRETS.add(token);
        return token;
    }

    private void assertProblem(ResponseEntity<String> response, HttpStatus status, String title, String detail) {
        assertThat(response.getStatusCode()).as("status (body: %s)", response.getBody()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .as("Content-Type %s", response.getHeaders().getContentType()).isTrue();
        JsonNode body = http.json(response);
        assertThat(body.get("status").asInt()).isEqualTo(status.value());
        assertThat(body.get("title").asText()).isEqualTo(title);
        assertThat(body.get("detail").asText()).isEqualTo(detail);
        assertThat(INTERNAL_FRAGMENTS).allSatisfy(fragment ->
            assertThat(response.getBody()).as("sem detalhe interno").doesNotContain(fragment));
        if (status == HttpStatus.UNAUTHORIZED) {
            assertThat(response.getHeaders().get(HttpHeaders.WWW_AUTHENTICATE)).containsExactly("Bearer");
        }
    }

    /** 401 da cadeia de segurança (sem token, token inválido/expirado, sessão revogada, conta inativa). */
    private void assertFilterUnauthorized(ResponseEntity<String> response) {
        assertProblem(response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_TITLE, FILTER_UNAUTHORIZED_DETAIL);
    }

    /** 401 do refresh, sem tokens no corpo. */
    private void assertRefreshUnauthorized(ResponseEntity<String> response) {
        assertProblem(response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_TITLE, REFRESH_FAILED_DETAIL);
        assertThat(response.getBody()).doesNotContain("accessToken").doesNotContain("refreshToken");
    }

    private static HttpHeaders jsonHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private static HttpHeaders bearerHeaders(Tokens tokens) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, tokens.bearer());
        return headers;
    }
}
