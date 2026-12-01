package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.application.account.AccountIdAlreadyExistsException;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.support.PostgresLockProbe;
import com.user.userapi.support.PostgresLockProbe.BlockedBackend;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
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
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T14: adaptador de persistência de contas contra um PostgreSQL real (Testcontainers) com as migrations V1 e V2.
 *
 * <p>Como no {@code EmployeePersistenceAdapterIT}, a transação do teste é desligada ({@code NOT_SUPPORTED}): os testes
 * de concorrência precisam de transações independentes e confirmadas, abertas com {@link TransactionTemplate} em
 * threads separadas. As tabelas da V2 e a de funcionários são esvaziadas antes de cada teste.
 *
 * <p>Para afirmar que uma transação está de fato bloqueada (e não só lenta), os testes consultam o
 * {@code pg_stat_activity} com o {@link PostgresLockProbe}; os prazos servem só para o teste não travar se o lock
 * não existir.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
@Import({AccountPersistenceAdapter.class, AccountJpaMapper.class})
class AccountPersistenceAdapterIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final String EMPLOYEE_ID = "123456789";
    private static final String ADMIN_ID = "900000001";
    private static final String OTHER_ADMIN_ID = "900000002";
    /** Hash fictício no formato BCrypt (60 caracteres); nunca corresponde a uma senha real. */
    private static final PasswordHash HASH = new PasswordHash("$2a$10$" + "x".repeat(53));

    @Autowired
    private AccountPersistenceAdapter adapter;

    @Autowired
    private AccountJpaRepository accountJpaRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private TransactionTemplate transactions;
    private PostgresLockProbe lockProbe;
    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE refresh_tokens, sessions, accounts, employees");
        transactions = new TransactionTemplate(transactionManager);
        lockProbe = new PostgresLockProbe(jdbcTemplate);
        executor = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    /** Funcionário mínimo direto no banco, para satisfazer a FK de contas EMPLOYEE. */
    private void insertEmployeeRow(String id) {
        jdbcTemplate.update("""
            INSERT INTO employees (id, name, email, department, role, status, created_at, updated_at)
            VALUES (?, 'Ana Souza', ?, 'Tecnologia', 'COORD', 'ACTIVE', now(), now())
            """, id, "ana." + id + "@itau-unibanco.com.br");
    }

    private Account employeeAccount() {
        insertEmployeeRow(EMPLOYEE_ID);
        Account account = Account.restore(EmployeeId.of(EMPLOYEE_ID), AccountType.EMPLOYEE, null, true, 0, null, NOW, NOW);
        adapter.insert(account);
        return account;
    }

    private Integer countAdmins() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM accounts WHERE type = 'ADMIN'", Integer.class);
    }

    private void await(CountDownLatch latch) throws InterruptedException {
        assertThat(latch.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).as("latch liberado no prazo").isTrue();
    }

    // Leitura de volta pelo mapeador: tipos de coluna (TIMESTAMPTZ, VARCHAR, INTEGER) compatíveis com o validate
    @Test
    void insertsAndReadsBackBothAccountTypes() {
        employeeAccount();
        adapter.insert(Account.newAdmin(EmployeeId.of(ADMIN_ID), HASH, NOW));

        Account employee = adapter.findById(EmployeeId.of(EMPLOYEE_ID)).orElseThrow();
        Account admin = adapter.findById(EmployeeId.of(ADMIN_ID)).orElseThrow();

        assertThat(employee.type()).isEqualTo(AccountType.EMPLOYEE);
        assertThat(employee.passwordHash()).isEmpty();
        assertThat(employee.passwordChangeRequired()).isTrue();
        assertThat(employee.createdAt()).isEqualTo(NOW);
        assertThat(admin.type()).isEqualTo(AccountType.ADMIN);
        assertThat(admin.passwordHash()).contains(HASH);
        assertThat(jdbcTemplate.queryForObject("SELECT employee_id FROM accounts WHERE id = ?", String.class,
            EMPLOYEE_ID)).isEqualTo(EMPLOYEE_ID);
        assertThat(jdbcTemplate.queryForObject("SELECT employee_id FROM accounts WHERE id = ?", String.class,
            ADMIN_ID)).isNull();
        assertThat(adapter.existsById(EmployeeId.of(EMPLOYEE_ID))).isTrue();
        assertThat(adapter.existsById(EmployeeId.of("111111111"))).isFalse();
        assertThat(adapter.findById(EmployeeId.of("111111111"))).isEmpty();
    }

    // R002-03 CA-02: a segunda conta com a mesma funcional é recusada pela pk_accounts e vira a exceção da porta
    @Test
    void duplicateIdIsRejectedByPrimaryKey() {
        insertEmployeeRow(ADMIN_ID);
        adapter.insert(Account.newAdmin(EmployeeId.of(ADMIN_ID), HASH, NOW));

        assertThatThrownBy(() -> adapter.insert(Account.restore(EmployeeId.of(ADMIN_ID), AccountType.EMPLOYEE, null, true, 0, null, NOW, NOW)))
            .isInstanceOf(AccountIdAlreadyExistsException.class);
        assertThatThrownBy(() -> adapter.insert(Account.newAdmin(EmployeeId.of(ADMIN_ID), HASH, NOW.plusSeconds(1))))
            .isInstanceOf(AccountIdAlreadyExistsException.class);

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM accounts", Integer.class)).isEqualTo(1);
        Account kept = adapter.findById(EmployeeId.of(ADMIN_ID)).orElseThrow();
        assertThat(kept.type()).isEqualTo(AccountType.ADMIN);
        assertThat(kept.createdAt()).isEqualTo(NOW);
    }

    // R002-03 CA-02 direto no banco (sem o adaptador): a restrição existe com o nome esperado
    @Test
    void duplicateIdInsertedDirectlyViolatesPkAccounts() {
        String insert = """
            INSERT INTO accounts (id, type, password_hash, password_change_required, created_at, updated_at)
            VALUES (?, 'ADMIN', ?, true, now(), now())
            """;
        jdbcTemplate.update(insert, ADMIN_ID, HASH.value());

        assertThatThrownBy(() -> jdbcTemplate.update(insert, ADMIN_ID, HASH.value()))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("pk_accounts");
    }

    // R002-20 CA-06: SELECT ... FOR UPDATE serializa duas transações na mesma conta; nenhuma falha deixa de contar
    @Test
    void forUpdateSerializesConcurrentTransactions() throws Exception {
        employeeAccount();
        EmployeeId id = EmployeeId.of(EMPLOYEE_ID);
        Queue<String> events = new ConcurrentLinkedQueue<>();
        CountDownLatch firstLocked = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        Future<?> first = executor.submit(() -> transactions.executeWithoutResult(status -> {
            Account account = adapter.findByIdForUpdate(id).orElseThrow();
            events.add("first:locked:" + account.failedAttempts());
            firstLocked.countDown();
            try {
                await(releaseFirst);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            account.registerFailedAttempt(NOW.plusSeconds(1));
            adapter.update(account);
            events.add("first:updated");
        }));
        await(firstLocked);

        Future<?> second = executor.submit(() -> transactions.executeWithoutResult(status -> {
            Account account = adapter.findByIdForUpdate(id).orElseThrow();
            events.add("second:locked:" + account.failedAttempts());
            account.registerFailedAttempt(NOW.plusSeconds(2));
            adapter.update(account);
        }));

        Optional<BlockedBackend> blocked = lockProbe.awaitBlocked(null, TIMEOUT);
        assertThat(blocked).as("a segunda transação fica parada no lock de linha").isPresent();
        // O Hibernate 6 gera "for no key update" no PostgreSQL para PESSIMISTIC_WRITE (observado em 30/11/2026); os
        // dois modos conflitam entre si, que é o que importa aqui. O teste prova a serialização, não o texto exato.
        assertThat(blocked.get().query()).as("SQL gerado pelo @Lock(PESSIMISTIC_WRITE)")
            .containsPattern("(?i)\\bfrom accounts\\b.*\\bfor (no key )?update\\b");
        assertThat(second).isNotDone();
        assertThat(events).containsExactly("first:locked:0");

        releaseFirst.countDown();
        first.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        second.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);

        // A segunda só leu a linha depois do commit da primeira: viu 1 tentativa, não o 0 de antes.
        assertThat(events).containsExactly("first:locked:0", "first:updated", "second:locked:1");
        Account stored = adapter.findById(id).orElseThrow();
        assertThat(stored.failedAttempts()).isEqualTo(2);
        assertThat(stored.updatedAt()).isEqualTo(NOW.plusSeconds(2));
    }

    // Design (adaptador): o lock de linha exige transação em curso (propagação MANDATORY)
    @Test
    void findByIdForUpdateRequiresTransaction() {
        employeeAccount();

        assertThatThrownBy(() -> adapter.findByIdForUpdate(EmployeeId.of(EMPLOYEE_ID)))
            .isInstanceOf(IllegalTransactionStateException.class);
    }

    // Atualização dentro da transação grava o estado mutável; conta inexistente nunca vira insert
    @Test
    void updateInsideTransactionPersistsMutableState() {
        employeeAccount();
        EmployeeId id = EmployeeId.of(EMPLOYEE_ID);

        transactions.executeWithoutResult(status -> {
            Account account = adapter.findByIdForUpdate(id).orElseThrow();
            account.changePassword(HASH, NOW.plusSeconds(30));
            adapter.update(account);
        });

        Account stored = adapter.findById(id).orElseThrow();
        assertThat(stored.passwordHash()).contains(HASH);
        assertThat(stored.passwordChangeRequired()).isFalse();
        assertThat(stored.updatedAt()).isEqualTo(NOW.plusSeconds(30));
        assertThat(stored.createdAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> adapter.update(Account.newAdmin(EmployeeId.of(ADMIN_ID), HASH, NOW)))
            .isInstanceOf(IllegalStateException.class);
        assertThat(adapter.existsById(EmployeeId.of(ADMIN_ID))).isFalse();
    }

    // R002-21: existsAdmin só é verdadeiro com uma conta do tipo ADMIN (contas EMPLOYEE não contam)
    @Test
    void existsAdmin() {
        assertThat(adapter.existsAdmin()).isFalse();

        employeeAccount();
        assertThat(adapter.existsAdmin()).isFalse();

        adapter.insert(Account.newAdmin(EmployeeId.of(ADMIN_ID), HASH, NOW));
        assertThat(adapter.existsAdmin()).isTrue();
    }

    // Spec 004, R004-09: existsAny é verdadeiro com qualquer conta, de qualquer tipo, e falso só sem nenhuma conta
    @Test
    void existsAnyReflectsAnyAccount() {
        assertThat(adapter.existsAny()).isFalse();

        // Funcionário sem conta não conta como conta
        insertEmployeeRow("223456789");
        assertThat(adapter.existsAny()).isFalse();

        employeeAccount();
        assertThat(adapter.existsAny()).isTrue();

        jdbcTemplate.execute("TRUNCATE refresh_tokens, sessions, accounts, employees");
        assertThat(adapter.existsAny()).isFalse();

        adapter.insert(Account.newAdmin(EmployeeId.of(ADMIN_ID), HASH, NOW));
        assertThat(adapter.existsAny()).isTrue();
    }

    // R002-21 CA-04: o lock consultivo serializa duas criações simultâneas do primeiro ADMIN; só um é criado
    @Test
    void advisoryLockSerializesBootstrap() throws Exception {
        Queue<String> events = new ConcurrentLinkedQueue<>();
        CountDownLatch firstLocked = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        Future<?> first = executor.submit(() -> transactions.executeWithoutResult(status -> {
            adapter.acquireAdminCreationLock();
            events.add("first:locked");
            firstLocked.countDown();
            try {
                await(releaseFirst);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            if (!adapter.existsAdmin()) {
                adapter.insert(Account.newAdmin(EmployeeId.of(ADMIN_ID), HASH, NOW));
                events.add("first:created");
            }
        }));
        await(firstLocked);

        Future<?> second = executor.submit(() -> transactions.executeWithoutResult(status -> {
            adapter.acquireAdminCreationLock();
            boolean exists = adapter.existsAdmin();
            events.add("second:locked:adminExists=" + exists);
            if (!exists) {
                adapter.insert(Account.newAdmin(EmployeeId.of(OTHER_ADMIN_ID), HASH, NOW));
                events.add("second:created");
            }
        }));

        Optional<BlockedBackend> blocked = lockProbe.awaitBlocked("advisory", TIMEOUT);
        assertThat(blocked).as("a segunda transação fica parada no lock consultivo").isPresent();
        assertThat(blocked.get().query()).containsIgnoringCase("pg_advisory_xact_lock");
        assertThat(second).isNotDone();

        releaseFirst.countDown();
        first.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        second.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);

        assertThat(events).containsExactly("first:locked", "first:created", "second:locked:adminExists=true");
        assertThat(countAdmins()).isEqualTo(1);
        assertThat(adapter.existsById(EmployeeId.of(ADMIN_ID))).isTrue();
        assertThat(adapter.existsById(EmployeeId.of(OTHER_ADMIN_ID))).isFalse();
    }

    /** Linhas do pg_locks do lock consultivo do ADMIN (chave de 64 bits dividida em classid/objid). */
    private Integer adminAdvisoryLocksHeldBy(Integer pid) {
        long key = AccountPersistenceAdapter.ADMIN_CREATION_LOCK_KEY;
        return jdbcTemplate.queryForObject("""
            SELECT count(*) FROM pg_locks
             WHERE locktype = 'advisory' AND granted AND objsubid = 1
               AND classid::text = ? AND objid::text = ?
               AND (CAST(? AS integer) IS NULL OR pid = CAST(? AS integer))
            """, Integer.class, Long.toString(key >>> 32), Long.toString(key & 0xFFFFFFFFL), pid, pid);
    }

    // Design (conferir): o JdbcTemplate usa a mesma conexão da transação JPA; o lock é liberado no commit
    @Test
    void adminCreationLockUsesTransactionConnectionAndIsReleasedOnCommit() {
        Integer locksInsideTransaction = transactions.execute(status -> {
            adapter.acquireAdminCreationLock();
            // pid da conexão usada pelo Hibernate nesta transação
            Integer jpaPid = ((Number) entityManager.createNativeQuery("SELECT pg_backend_pid()")
                .getSingleResult()).intValue();
            return adminAdvisoryLocksHeldBy(jpaPid);
        });

        assertThat(locksInsideTransaction).as("lock mantido pela conexão da transação JPA").isEqualTo(1);
        assertThat(adminAdvisoryLocksHeldBy(null)).as("lock liberado após o commit").isZero();
    }

    // Design (adaptador): o lock consultivo exige transação em curso (MANDATORY); sem ela, nada é adquirido
    @Test
    void adminCreationLockRequiresTransaction() {
        assertThatThrownBy(() -> adapter.acquireAdminCreationLock())
            .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(adminAdvisoryLocksHeldBy(null)).isZero();
    }

    static Stream<Arguments> invalidAccountRows() {
        String hash60 = HASH.value();
        return Stream.of(
            Arguments.of("ck_accounts_id_format", "012345678", "ADMIN", null, hash60, true, 0),
            Arguments.of("ck_accounts_id_format", "12345678", "ADMIN", null, hash60, true, 0),
            Arguments.of("ck_accounts_employee_link", ADMIN_ID, "ADMIN", EMPLOYEE_ID, hash60, true, 0),
            Arguments.of("ck_accounts_employee_link", ADMIN_ID, "EMPLOYEE", EMPLOYEE_ID, null, true, 0),
            Arguments.of("ck_accounts_password_hash_length", ADMIN_ID, "ADMIN", null, hash60.substring(1), true, 0),
            Arguments.of("ck_accounts_no_password_requires_change", EMPLOYEE_ID, "EMPLOYEE", EMPLOYEE_ID, null,
                false, 0),
            Arguments.of("ck_accounts_failed_attempts", ADMIN_ID, "ADMIN", null, hash60, true, 5),
            Arguments.of("ck_accounts_failed_attempts", ADMIN_ID, "ADMIN", null, hash60, true, -1),
            Arguments.of("fk_accounts_employee", "555555555", "EMPLOYEE", "555555555", null, true, 0));
    }

    // R002-01, R002-03, design (Dados): as restrições nomeadas da V2 recusam linhas inválidas gravadas direto no banco
    @ParameterizedTest(name = "{0}: id={1}, type={2}, employee_id={3}")
    @MethodSource("invalidAccountRows")
    void checkConstraintsRejectInvalidRows(String constraint, String id, String type, String employeeId,
                                          String passwordHash, boolean changeRequired, int failedAttempts) {
        insertEmployeeRow(EMPLOYEE_ID);

        assertThatThrownBy(() -> jdbcTemplate.update("""
            INSERT INTO accounts (id, type, employee_id, password_hash, password_change_required, failed_attempts,
                                  created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, now(), now())
            """, id, type, employeeId, passwordHash, changeRequired, failedAttempts))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining(constraint);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM accounts", Integer.class)).isZero();
    }

    /*
     * Design (Dados): "toda conta EMPLOYEE aponta para um funcionário com a mesma funcional" é garantido por
     * fk_accounts_employee + ck_accounts_employee_link. Com employee_id nulo, a FK não se aplica e a expressão
     * "employee_id = id" vale NULL; um CHECK com resultado NULL é considerado satisfeito no PostgreSQL. Este teste
     * cobre esse caso de borda.
     */
    // Design (Dados): conta EMPLOYEE sem employee_id é recusada pela ck_accounts_employee_link
    @Test
    void employeeAccountWithoutEmployeeIdIsRejected() {
        insertEmployeeRow(EMPLOYEE_ID);

        assertThatThrownBy(() -> jdbcTemplate.update("""
            INSERT INTO accounts (id, type, employee_id, password_change_required, created_at, updated_at)
            VALUES (?, 'EMPLOYEE', NULL, true, now(), now())
            """, EMPLOYEE_ID))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("ck_accounts_employee_link");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM accounts", Integer.class)).isZero();
    }

    /*
     * O PostgreSQL testa as CHECK em ordem alfabética de nome; um tipo inválido sempre viola antes a
     * ck_accounts_employee_link. Por isso a ck_accounts_type é conferida aqui: a linha é recusada e a restrição
     * existe no catálogo com a lista de tipos do domínio.
     */
    // Design (Dados): tipo fora de EMPLOYEE/ADMIN é recusado; ck_accounts_type existe com os dois valores
    @Test
    void unknownAccountTypeIsRejected() {
        assertThatThrownBy(() -> jdbcTemplate.update("""
            INSERT INTO accounts (id, type, password_hash, password_change_required, created_at, updated_at)
            VALUES (?, 'MANAGER', ?, true, now(), now())
            """, ADMIN_ID, HASH.value()))
            .isInstanceOf(DataIntegrityViolationException.class);

        String definition = jdbcTemplate.queryForObject(
            "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'ck_accounts_type'", String.class);
        assertThat(definition).contains("'EMPLOYEE'").contains("'ADMIN'");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM accounts", Integer.class)).isZero();
    }

    // Controle positivo das restrições: as duas formas válidas de linha são aceitas
    @Test
    void validRowsOfBothTypesAreAccepted() {
        insertEmployeeRow(EMPLOYEE_ID);
        String insert = """
            INSERT INTO accounts (id, type, employee_id, password_hash, password_change_required, failed_attempts,
                                  created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, now(), now())
            """;

        jdbcTemplate.update(insert, EMPLOYEE_ID, "EMPLOYEE", EMPLOYEE_ID, null, true, 4);
        jdbcTemplate.update(insert, ADMIN_ID, "ADMIN", null, HASH.value(), false, 0);

        assertThat(jdbcTemplate.queryForList("SELECT id FROM accounts ORDER BY id", String.class))
            .isEqualTo(List.of(EMPLOYEE_ID, ADMIN_ID));
        assertThat(accountJpaRepository.count()).isEqualTo(2);
    }
}
