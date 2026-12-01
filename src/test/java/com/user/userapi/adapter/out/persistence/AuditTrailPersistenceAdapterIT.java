package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.audit.AuditActor;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.audit.EmployeeSnapshot;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
 * T06: adaptador de persistência da auditoria contra um PostgreSQL real (Testcontainers), com a V5 aplicada pelo
 * Flyway e o schema validado pelo Hibernate. Transação do teste desligada ({@code NOT_SUPPORTED}), como nos demais
 * {@code *PersistenceAdapterIT}: cada caso abre a própria transação quando precisa.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
@Import({AuditTrailPersistenceAdapter.class, AuditRecordJpaMapper.class})
class AuditTrailPersistenceAdapterIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final EmployeeId TARGET = EmployeeId.of("123456789");
    private static final AuditActor COORD = new AuditActor(EmployeeId.of("200000001"), AccountType.EMPLOYEE);

    @Autowired
    private AuditTrailPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactions;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE audit_record_changes, audit_records");
        transactions = new TransactionTemplate(transactionManager);
    }

    private void appendInTransaction(AuditRecord record) {
        transactions.executeWithoutResult(status -> adapter.append(record));
    }

    // R004-02, R004-05 CA-01: registro e mudanças gravados, na ordem do domínio, com instante em UTC
    @Test
    void persistsRecordWithChangesInOrder() {
        EmployeeSnapshot before = new EmployeeSnapshot(TARGET, "Ana Souza", "ana@itau-unibanco.com.br",
            "Tecnologia", Role.TEAM_MEMBER, EmployeeStatus.ACTIVE);
        EmployeeSnapshot after = new EmployeeSnapshot(TARGET, "Ana Lima", "ana@itau-unibanco.com.br",
            "Arquitetura", Role.COORD, EmployeeStatus.ACTIVE);

        appendInTransaction(AuditRecord.employeeUpdated(COORD, before, after, NOW));

        Map<String, Object> row = jdbcTemplate.queryForMap(
            "SELECT id, occurred_at, actor_id, actor_type, action, target_id FROM audit_records");
        assertThat(row.get("actor_id")).isEqualTo("200000001");
        assertThat(row.get("actor_type")).isEqualTo("EMPLOYEE");
        assertThat(row.get("action")).isEqualTo("EMPLOYEE_UPDATED");
        assertThat(row.get("target_id")).isEqualTo("123456789");
        assertThat(((Timestamp) row.get("occurred_at")).toInstant()).isEqualTo(NOW);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT to_char(occurred_at AT TIME ZONE 'UTC', 'YYYY-MM-DD HH24:MI:SS') FROM audit_records",
            String.class)).isEqualTo("2026-12-01 10:00:00");

        List<Map<String, Object>> changes = jdbcTemplate.queryForList(
            "SELECT position, field, old_value, new_value FROM audit_record_changes WHERE audit_record_id = ? "
                + "ORDER BY position", row.get("id"));
        assertThat(changes).extracting(change -> change.get("position"), change -> change.get("field"),
                change -> change.get("old_value"), change -> change.get("new_value"))
            .containsExactly(
                tuple(0, "NAME", "Ana Souza", "Ana Lima"),
                tuple(1, "DEPARTMENT", "Tecnologia", "Arquitetura"),
                tuple(2, "ROLE", "TEAM_MEMBER", "COORD"));

        appendInTransaction(AuditRecord.employeePasswordReset(COORD, TARGET, NOW));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM audit_records", Long.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForList(
            "SELECT old_value, new_value FROM audit_record_changes WHERE field = 'PASSWORD'"))
            .singleElement()
            .satisfies(change -> {
                assertThat(change.get("old_value")).isNull();
                assertThat(change.get("new_value")).isNull();
            });
    }

    // R004-03: fora de transação, a auditoria falha (MANDATORY) e nada é gravado sozinho
    @Test
    void failsWithoutTransaction() {
        AuditRecord record = AuditRecord.employeeDeleted(COORD, TARGET, NOW);

        assertThatThrownBy(() -> adapter.append(record)).isInstanceOf(IllegalTransactionStateException.class);

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM audit_records", Long.class)).isZero();
    }

    // R004-04: o banco também recusa valores na linha de redefinição de senha e mudança sem valor novo
    @Test
    void databaseRejectsPasswordChangeWithValues() {
        Long id = jdbcTemplate.queryForObject("""
            INSERT INTO audit_records (occurred_at, actor_id, actor_type, action, target_id)
            VALUES (now(), '200000001', 'EMPLOYEE', 'EMPLOYEE_PASSWORD_RESET', '123456789') RETURNING id
            """, Long.class);

        assertThatThrownBy(() -> jdbcTemplate.update("""
            INSERT INTO audit_record_changes (audit_record_id, position, field, old_value, new_value)
            VALUES (?, 0, 'PASSWORD', NULL, 'valor-ficticio')
            """, id))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("ck_audit_record_changes_password_without_values");
        assertThatThrownBy(() -> jdbcTemplate.update("""
            INSERT INTO audit_record_changes (audit_record_id, position, field, old_value, new_value)
            VALUES (?, 0, 'PASSWORD', 'valor-ficticio', NULL)
            """, id))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("ck_audit_record_changes_password_without_values");
        assertThatThrownBy(() -> jdbcTemplate.update("""
            INSERT INTO audit_record_changes (audit_record_id, position, field, old_value, new_value)
            VALUES (?, 0, 'NAME', 'Ana', NULL)
            """, id))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("ck_audit_record_changes_new_value");

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM audit_record_changes", Long.class)).isZero();
    }
}
