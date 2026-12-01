package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.support.AuthFixtures;
import com.user.userapi.support.AuthHttp;
import com.user.userapi.support.AuthHttp.Tokens;
import com.user.userapi.support.MutableClock;
import com.user.userapi.support.MutableClockTestConfiguration;
import com.user.userapi.support.TestSecurityProperties;
import java.time.Duration;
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
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T21: rotação concorrente do refresh token (R002-13), ponta a ponta contra a aplicação real e PostgreSQL de
 * Testcontainers. Várias threads enviam {@code POST /auth/refresh} com o mesmo refresh token, liberadas juntas por um
 * {@link CountDownLatch}; todas as esperas têm tempo limite.
 *
 * <p>Repetido algumas vezes para aumentar a chance de sobreposição real entre as transações. A conta é gravada com
 * {@link AuthFixtures} (até a spec 003, a API não cria contas com senha utilizável).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(MutableClockTestConfiguration.class)
class RefreshConcurrencyIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final int THREADS = 8;
    private static final Duration TIMEOUT = Duration.ofSeconds(60);
    private static final String REFRESH_FAILED_DETAIL = "Sessão inválida ou expirada. Faça login novamente.";
    private static final String FILTER_UNAUTHORIZED_DETAIL = "Autenticação ausente, inválida ou expirada.";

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

    // R002-13 CA-01, CA-02, CA-03
    @RepeatedTest(5)
    void concurrentRefreshYieldsAtMostOneSuccessAndRevokesSession() throws Exception {
        Tokens login = http.loginOk(fixtures.admin(false));
        String sessionId = http.jwtClaims(login.accessToken()).get("sid").asText();
        clock.advance(Duration.ofMinutes(1));

        List<ResponseEntity<String>> responses = concurrentRefresh(login.refreshToken());

        // CA-01: no máximo um 200; os demais 401 (nunca 500 nem outro status)
        List<ResponseEntity<String>> successes = responses.stream()
            .filter(response -> response.getStatusCode() == HttpStatus.OK).toList();
        List<ResponseEntity<String>> failures = responses.stream()
            .filter(response -> response.getStatusCode() != HttpStatus.OK).toList();
        assertThat(successes).hasSizeLessThanOrEqualTo(1);
        assertThat(failures).hasSizeGreaterThanOrEqualTo(THREADS - 1).allSatisfy(response -> {
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(http.json(response).get("detail").asText()).isEqualTo(REFRESH_FAILED_DETAIL);
            assertThat(response.getBody()).doesNotContain("accessToken").doesNotContain("refreshToken");
        });

        // CA-02: a perdedora é tratada como reutilização: sessão inteira revogada
        assertThat(jdbc.queryForObject("SELECT revocation_reason FROM sessions WHERE id = ?::uuid", String.class,
            sessionId)).isEqualTo("REFRESH_REUSE");
        assertFilterUnauthorized(http.listEmployees(login.bearer()));
        for (ResponseEntity<String> success : successes) {
            Tokens winner = http.tokens(success);
            assertFilterUnauthorized(http.listEmployees(winner.bearer()));
            ResponseEntity<String> winnerRefresh = http.refresh(winner.refreshToken());
            assertThat(winnerRefresh.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(http.json(winnerRefresh).get("detail").asText()).isEqualTo(REFRESH_FAILED_DETAIL);
        }

        // CA-03: nunca dois refresh tokens não usados na mesma sessão; no máximo um emitido além do original
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM refresh_tokens WHERE session_id = ?::uuid AND used_at IS NULL", Integer.class,
            sessionId)).isLessThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE session_id = ?::uuid",
            Integer.class, sessionId)).isEqualTo(1 + successes.size());
    }

    private List<ResponseEntity<String>> concurrentRefresh(String refreshToken) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            CountDownLatch ready = new CountDownLatch(THREADS);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<ResponseEntity<String>>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
                    return http.refresh(refreshToken);
                }));
            }
            assertThat(ready.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<ResponseEntity<String>> responses = new ArrayList<>();
            for (Future<ResponseEntity<String>> future : futures) {
                responses.add(future.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS));
            }
            return responses;
        } finally {
            executor.shutdownNow();
        }
    }

    private void assertFilterUnauthorized(ResponseEntity<String> response) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(http.json(response).get("detail").asText()).isEqualTo(FILTER_UNAUTHORIZED_DETAIL);
    }
}
