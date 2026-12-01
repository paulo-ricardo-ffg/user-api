package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.account.RefreshTokenEntry;
import com.user.userapi.domain.account.RefreshTokenHash;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.account.Session;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.support.PostgresLockProbe;
import com.user.userapi.support.PostgresLockProbe.BlockedBackend;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T14: adaptador de persistência de sessões e refresh tokens contra um PostgreSQL real (Testcontainers).
 *
 * <p>Revogação e marcação de uso são atualizações condicionais; aqui se confirma no banco real que a contagem de
 * linhas devolvida pelos métodos {@code @Modifying} só é positiva uma vez, inclusive entre transações concorrentes,
 * e que o índice parcial {@code ux_refresh_tokens_one_current} impede dois tokens atuais na mesma sessão.
 * Transação do teste desligada ({@code NOT_SUPPORTED}), como no {@code EmployeePersistenceAdapterIT}.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
@Import({SessionPersistenceAdapter.class, SessionJpaMapper.class, AccountPersistenceAdapter.class,
    AccountJpaMapper.class})
class SessionPersistenceAdapterIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final EmployeeId ACCOUNT_A = EmployeeId.of("900000001");
    private static final EmployeeId ACCOUNT_B = EmployeeId.of("900000002");
    /** Hash fictício no formato BCrypt (60 caracteres); nunca corresponde a uma senha real. */
    private static final PasswordHash HASH = new PasswordHash("$2a$10$" + "x".repeat(53));
    private static final RefreshTokenHash TOKEN_1 = RefreshTokenHash.of("refresh-token-ficticio-1");
    private static final RefreshTokenHash TOKEN_2 = RefreshTokenHash.of("refresh-token-ficticio-2");

    @Autowired
    private SessionPersistenceAdapter adapter;

    @Autowired
    private AccountPersistenceAdapter accounts;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactions;
    private PostgresLockProbe lockProbe;
    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE refresh_tokens, sessions, accounts, employees");
        // Contas ADMIN não dependem de funcionário (employee_id nulo), o que simplifica o cenário.
        accounts.insert(Account.newAdmin(ACCOUNT_A, HASH, NOW));
        accounts.insert(Account.newAdmin(ACCOUNT_B, HASH, NOW));
        transactions = new TransactionTemplate(transactionManager);
        lockProbe = new PostgresLockProbe(jdbcTemplate);
        executor = Executors.newFixedThreadPool(8);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    private Session openSession(EmployeeId account, Instant startedAt) {
        Session session = Session.open(SessionId.newRandom(), account, startedAt);
        adapter.insert(session);
        return session;
    }

    // Design (conferir): UUID e TIMESTAMPTZ fazem a ida e volta sem perda; refresh token gravado só como hash
    @Test
    void sessionAndRefreshTokenRoundTrip() {
        Session session = openSession(ACCOUNT_A, NOW);
        adapter.addRefreshToken(session.id(), TOKEN_1, NOW);

        Session stored = adapter.findById(session.id()).orElseThrow();
        RefreshTokenEntry token = adapter.findRefreshToken(TOKEN_1).orElseThrow();

        assertThat(stored.id()).isEqualTo(session.id());
        assertThat(stored.accountId()).isEqualTo(ACCOUNT_A);
        assertThat(stored.startedAt()).isEqualTo(NOW);
        assertThat(stored.expiresAt()).isEqualTo(NOW.plus(Session.DURATION));
        assertThat(stored.revokedAt()).isEmpty();
        assertThat(stored.revocationReason()).isEmpty();
        assertThat(token.sessionId()).isEqualTo(session.id());
        assertThat(token.issuedAt()).isEqualTo(NOW);
        assertThat(token.usedAt()).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT data_type FROM information_schema.columns "
            + "WHERE table_name = 'sessions' AND column_name = 'id'", String.class)).isEqualTo("uuid");
        assertThat(adapter.findById(SessionId.newRandom())).isEmpty();
        assertThat(adapter.findRefreshToken(TOKEN_2)).isEmpty();
    }

    // R002-15: a revogação condicional só afeta a linha na primeira vez; motivo e instante da primeira são mantidos
    @Test
    void revokeOnlyOnce() {
        Session session = openSession(ACCOUNT_A, NOW);

        boolean first = adapter.revoke(session.id(), RevocationReason.LOGOUT, NOW.plusSeconds(10));
        boolean second = adapter.revoke(session.id(), RevocationReason.REFRESH_REUSE, NOW.plusSeconds(20));
        boolean unknown = adapter.revoke(SessionId.newRandom(), RevocationReason.LOGOUT, NOW.plusSeconds(30));

        assertThat(first).isTrue();
        assertThat(second).isFalse();
        assertThat(unknown).isFalse();
        Session stored = adapter.findById(session.id()).orElseThrow();
        assertThat(stored.revokedAt()).contains(NOW.plusSeconds(10));
        assertThat(stored.revocationReason()).contains(RevocationReason.LOGOUT);
    }

    // Design (conferir clearAutomatically): leitura depois da revogação, na mesma transação, já vê a sessão revogada
    @Test
    void revokeInsideTransactionIsVisibleToLaterRead() {
        Session session = openSession(ACCOUNT_A, NOW);

        Session readBack = transactions.execute(status -> {
            assertThat(adapter.findById(session.id()).orElseThrow().isRevoked()).isFalse();
            assertThat(adapter.revoke(session.id(), RevocationReason.PASSWORD_CHANGED, NOW.plusSeconds(5))).isTrue();
            return adapter.findById(session.id()).orElseThrow();
        });

        assertThat(readBack.isRevoked()).isTrue();
        assertThat(readBack.revocationReason()).contains(RevocationReason.PASSWORD_CHANGED);
    }

    // R002-16, R002-17, R002-20: revoga só as sessões ativas da conta; revogadas antes e de outras contas não mudam
    @Test
    void revokeAllActiveByAccountLeavesOtherAccounts() {
        Session activeA1 = openSession(ACCOUNT_A, NOW);
        Session activeA2 = openSession(ACCOUNT_A, NOW.plusSeconds(1));
        Session alreadyRevokedA = openSession(ACCOUNT_A, NOW.plusSeconds(2));
        adapter.revoke(alreadyRevokedA.id(), RevocationReason.LOGOUT, NOW.plusSeconds(3));
        Session activeB = openSession(ACCOUNT_B, NOW);

        int revoked = adapter.revokeAllActiveByAccount(ACCOUNT_A, RevocationReason.PASSWORD_CHANGED,
            NOW.plusSeconds(60));
        int revokedAgain = adapter.revokeAllActiveByAccount(ACCOUNT_A, RevocationReason.ACCOUNT_LOCKED,
            NOW.plusSeconds(120));

        assertThat(revoked).isEqualTo(2);
        assertThat(revokedAgain).isZero();
        for (Session session : List.of(activeA1, activeA2)) {
            Session stored = adapter.findById(session.id()).orElseThrow();
            assertThat(stored.revokedAt()).contains(NOW.plusSeconds(60));
            assertThat(stored.revocationReason()).contains(RevocationReason.PASSWORD_CHANGED);
        }
        Session keptRevoked = adapter.findById(alreadyRevokedA.id()).orElseThrow();
        assertThat(keptRevoked.revokedAt()).contains(NOW.plusSeconds(3));
        assertThat(keptRevoked.revocationReason()).contains(RevocationReason.LOGOUT);
        Session otherAccount = adapter.findById(activeB.id()).orElseThrow();
        assertThat(otherAccount.isRevoked()).isFalse();
        assertThat(otherAccount.isActiveAt(NOW.plusSeconds(120))).isTrue();
    }

    // Spec 003, R003-13 CA-03: a V4 aceita o motivo PASSWORD_RESET na revogação de todas as sessões da conta
    @Test
    void passwordResetReasonIsAccepted() {
        Session first = openSession(ACCOUNT_A, NOW);
        Session second = openSession(ACCOUNT_A, NOW.plusSeconds(1));
        Session other = openSession(ACCOUNT_B, NOW);

        int revoked = adapter.revokeAllActiveByAccount(ACCOUNT_A, RevocationReason.PASSWORD_RESET,
            NOW.plusSeconds(30));

        assertThat(revoked).isEqualTo(2);
        for (Session session : List.of(first, second)) {
            Session stored = adapter.findById(session.id()).orElseThrow();
            assertThat(stored.revokedAt()).contains(NOW.plusSeconds(30));
            assertThat(stored.revocationReason()).contains(RevocationReason.PASSWORD_RESET);
        }
        assertThat(jdbcTemplate.queryForObject("SELECT revocation_reason FROM sessions WHERE id = ?", String.class,
            first.id().value())).isEqualTo("PASSWORD_RESET");
        assertThat(adapter.findById(other.id()).orElseThrow().isRevoked()).isFalse();
        // A restrição continua recusando motivos desconhecidos
        assertThatThrownBy(() -> jdbcTemplate.update(
            "UPDATE sessions SET revoked_at = ?, revocation_reason = 'UNKNOWN' WHERE id = ?",
            Timestamp.from(NOW.plusSeconds(40)), other.id().value()))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("ck_sessions_revocation_reason");
    }

    // R002-13 CA-01: duas transações marcam o mesmo token; a segunda espera o lock de linha e afeta 0 linhas
    @Test
    void markUsedSucceedsOnlyOnceAcrossConcurrentTransactions() throws Exception {
        Session session = openSession(ACCOUNT_A, NOW);
        adapter.addRefreshToken(session.id(), TOKEN_1, NOW);
        CountDownLatch firstMarked = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        Future<Boolean> first = executor.submit(() -> transactions.execute(status -> {
            boolean marked = adapter.markRefreshTokenUsed(TOKEN_1, NOW.plusSeconds(10));
            firstMarked.countDown();
            try {
                assertThat(releaseFirst.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            return marked;
        }));
        assertThat(firstMarked.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();

        Future<Boolean> second = executor.submit(
            () -> transactions.execute(status -> adapter.markRefreshTokenUsed(TOKEN_1, NOW.plusSeconds(20))));

        Optional<BlockedBackend> blocked = lockProbe.awaitBlocked(null, TIMEOUT);
        assertThat(blocked).as("a segunda transação espera o lock de linha da primeira").isPresent();
        assertThat(blocked.get().query()).containsIgnoringCase("update").containsIgnoringCase("refresh_tokens");
        assertThat(second).isNotDone();

        releaseFirst.countDown();
        assertThat(first.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        assertThat(second.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isFalse();
        assertThat(adapter.findRefreshToken(TOKEN_1).orElseThrow().usedAt()).isEqualTo(NOW.plusSeconds(10));
        assertThat(adapter.markRefreshTokenUsed(TOKEN_1, NOW.plusSeconds(30))).isFalse();
    }

    // R002-13 CA-01: várias transações largadas juntas sobre o mesmo token; exatamente uma marca o uso
    @Test
    void markUsedBurstHasExactlyOneWinner() throws Exception {
        Session session = openSession(ACCOUNT_A, NOW);
        adapter.addRefreshToken(session.id(), TOKEN_1, NOW);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            Instant usedAt = NOW.plusSeconds(10 + i);
            Callable<Boolean> attempt = () -> {
                assertThat(start.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
                return transactions.execute(status -> adapter.markRefreshTokenUsed(TOKEN_1, usedAt));
            };
            results.add(executor.submit(attempt));
        }

        start.countDown();
        int winners = 0;
        for (Future<Boolean> result : results) {
            if (result.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                winners++;
            }
        }

        assertThat(winners).isEqualTo(1);
        assertThat(adapter.findRefreshToken(TOKEN_1).orElseThrow().usedAt()).isNotNull();
    }

    // R002-13 CA-03: o índice parcial recusa um segundo token atual na mesma sessão; após o uso, a rotação grava o novo
    @Test
    void secondCurrentTokenForSessionIsRejected() {
        Session session = openSession(ACCOUNT_A, NOW);
        Session other = openSession(ACCOUNT_B, NOW);
        adapter.addRefreshToken(session.id(), TOKEN_1, NOW);

        assertThatThrownBy(() -> adapter.addRefreshToken(session.id(), TOKEN_2, NOW.plusSeconds(1)))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("ux_refresh_tokens_one_current");
        assertThat(adapter.findRefreshToken(TOKEN_2)).isEmpty();

        // Outra sessão tem o próprio token atual, sem conflito com o da primeira.
        RefreshTokenHash otherToken = RefreshTokenHash.of("refresh-token-ficticio-outra-sessao");
        adapter.addRefreshToken(other.id(), otherToken, NOW);

        // Rotação: marca o atual como usado e só então grava o novo.
        assertThat(adapter.markRefreshTokenUsed(TOKEN_1, NOW.plusSeconds(2))).isTrue();
        adapter.addRefreshToken(session.id(), TOKEN_2, NOW.plusSeconds(2));

        assertThat(jdbcTemplate.queryForObject(
            "SELECT count(*) FROM refresh_tokens WHERE session_id = ? AND used_at IS NULL", Integer.class,
            session.id().value())).isEqualTo(1);
        assertThat(adapter.findRefreshToken(TOKEN_2).orElseThrow().usedAt()).isNull();
        assertThat(adapter.findRefreshToken(otherToken).orElseThrow().usedAt()).isNull();
    }

    static Stream<Arguments> invalidSessionRows() {
        Timestamp start = Timestamp.from(NOW);
        Timestamp later = Timestamp.from(NOW.plusSeconds(60));
        return Stream.of(
            Arguments.of("ck_sessions_expiry", start, start, null, null),
            Arguments.of("ck_sessions_expiry", later, start, null, null),
            Arguments.of("ck_sessions_revocation", start, later, later, null),
            Arguments.of("ck_sessions_revocation", start, later, null, "LOGOUT"),
            Arguments.of("ck_sessions_revocation_reason", start, later, later, "EXPIRED"));
    }

    // Design (Dados): as restrições de sessões recusam linhas inválidas gravadas direto no banco
    @ParameterizedTest(name = "{0}: revoked_at={3}, reason={4}")
    @MethodSource("invalidSessionRows")
    void checkConstraintsRejectInvalidSessionRows(String constraint, Timestamp startedAt, Timestamp expiresAt,
                                                  Timestamp revokedAt, String reason) {
        assertThatThrownBy(() -> jdbcTemplate.update("""
            INSERT INTO sessions (id, account_id, started_at, expires_at, revoked_at, revocation_reason)
            VALUES (?, ?, ?, ?, ?, ?)
            """, UUID.randomUUID(), ACCOUNT_A.value(), startedAt, expiresAt, revokedAt, reason))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining(constraint);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM sessions", Integer.class)).isZero();
    }

    // Design (Dados): FK de sessão para conta e de token para sessão; hash fora do formato é recusado
    @Test
    void foreignKeysAndHashFormatAreEnforced() {
        Session session = openSession(ACCOUNT_A, NOW);

        assertThatThrownBy(() -> jdbcTemplate.update("""
            INSERT INTO sessions (id, account_id, started_at, expires_at) VALUES (?, '111111111', now(),
                now() + interval '4 hours')
            """, UUID.randomUUID()))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("fk_sessions_account");
        assertThatThrownBy(() -> jdbcTemplate.update(
            "INSERT INTO refresh_tokens (token_hash, session_id, issued_at) VALUES (?, ?, now())",
            TOKEN_1.value(), UUID.randomUUID()))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("fk_refresh_tokens_session");
        assertThatThrownBy(() -> jdbcTemplate.update(
            "INSERT INTO refresh_tokens (token_hash, session_id, issued_at) VALUES (?, ?, now())",
            "A".repeat(64), session.id().value()))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("ck_refresh_tokens_hash_format");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM refresh_tokens", Integer.class)).isZero();
    }
}
