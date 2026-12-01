package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AccountIdAlreadyExistsException;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.employee.EmployeeId;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Tradução de erros e uso do lock consultivo, com o repositório do Spring Data e o {@link JdbcTemplate} mockados (sem
 * contexto Spring). O comportamento contra o PostgreSQL real fica nos testes de integração.
 */
@ExtendWith(MockitoExtension.class)
class AccountPersistenceAdapterTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final EmployeeId ID = EmployeeId.of("123456789");

    @Mock
    private AccountJpaRepository repository;
    @Mock
    private JdbcTemplate jdbcTemplate;

    private final AccountJpaMapper mapper = new AccountJpaMapper();
    private AccountPersistenceAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new AccountPersistenceAdapter(repository, mapper, jdbcTemplate);
    }

    /** Mesmo formato que o Spring produz quando o Hibernate informa uma violação de constraint. */
    private static DataIntegrityViolationException violationOf(String constraintName) {
        ConstraintViolationException cause = new ConstraintViolationException(
            "could not execute statement", new SQLException("violação", "23505"), constraintName);
        return new DataIntegrityViolationException("could not execute statement", cause);
    }

    // R002-03 CA-02: funcional repetida na PK de contas vira a exceção tratada pelos laços de nova tentativa
    @Test
    void primaryKeyViolationBecomesAccountIdAlreadyExists() {
        when(repository.saveAndFlush(any())).thenThrow(violationOf("pk_accounts"));

        assertThatThrownBy(() -> adapter.insert(Account.restore(ID, AccountType.EMPLOYEE, null, true, 0, null, NOW, NOW)))
            .isInstanceOf(AccountIdAlreadyExistsException.class);
    }

    // Qualquer outra violação (ou sem nome conhecido) é relançada sem tradução (500 genérico)
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"fk_accounts_employee", "ck_accounts_employee_link", "pk_employees"})
    void otherViolationsAreRethrown(String constraint) {
        DataIntegrityViolationException violation = violationOf(constraint);
        when(repository.saveAndFlush(any())).thenThrow(violation);

        assertThatThrownBy(() -> adapter.insert(Account.restore(ID, AccountType.EMPLOYEE, null, true, 0, null, NOW, NOW))).isSameAs(violation);
    }

    // A inserção usa uma entidade marcada como nova, para o Spring Data chamar persist (e não merge)
    @Test
    void insertPersistsNewEntity() {
        adapter.insert(Account.restore(ID, AccountType.EMPLOYEE, null, true, 0, null, NOW, NOW));

        ArgumentCaptor<AccountJpaEntity> entity = ArgumentCaptor.forClass(AccountJpaEntity.class);
        verify(repository).saveAndFlush(entity.capture());
        assertThat(entity.getValue().isNew()).isTrue();
        assertThat(entity.getValue().getId()).isEqualTo("123456789");
    }

    // Atualização copia o estado sobre a entidade gerenciada; conta inexistente é erro, nunca insert
    @Test
    void updateCopiesStateOntoManagedEntity() {
        AccountJpaEntity managed = mapper.toExistingEntity(Account.restore(ID, AccountType.EMPLOYEE, null, true, 0, null, NOW, NOW));
        when(repository.findById("123456789")).thenReturn(Optional.of(managed));
        PasswordHash hash = new PasswordHash("$2a$10$" + "y".repeat(53));
        Account changed = Account.restore(ID, AccountType.EMPLOYEE, hash, false, 1, null, NOW, NOW.plusSeconds(5));

        adapter.update(changed);

        assertThat(managed.getPasswordHash()).isEqualTo(hash.value());
        assertThat(managed.getFailedAttempts()).isEqualTo(1);
        verify(repository).flush();

        when(repository.findById("123456789")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> adapter.update(changed)).isInstanceOf(IllegalStateException.class);
    }

    // R002-21 CA-04: o lock consultivo usa a chave constante documentada
    @Test
    @SuppressWarnings("unchecked")
    void adminCreationLockUsesConstantKey() {
        adapter.acquireAdminCreationLock();

        verify(jdbcTemplate).query(eq("SELECT pg_advisory_xact_lock(?)"), any(ResultSetExtractor.class),
            eq(AccountPersistenceAdapter.ADMIN_CREATION_LOCK_KEY));
    }

    // existsAdmin consulta pelo tipo ADMIN
    @Test
    void existsAdminQueriesByType() {
        when(repository.existsByType(AccountType.ADMIN)).thenReturn(true);

        assertThat(adapter.existsAdmin()).isTrue();
    }
}
