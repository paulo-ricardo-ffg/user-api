package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Conversão entre {@link Account} e {@link AccountJpaEntity}, sem banco. Hashes fictícios. */
class AccountJpaMapperTest {

    private static final Instant CREATED = Instant.parse("2026-11-01T09:00:00Z");
    private static final Instant UPDATED = Instant.parse("2026-11-30T10:00:00Z");
    private static final EmployeeId ID = EmployeeId.of("123456789");
    /** 60 caracteres, como um hash BCrypt (fictício). */
    private static final PasswordHash HASH = new PasswordHash("$2a$10$" + "x".repeat(53));

    private final AccountJpaMapper mapper = new AccountJpaMapper();

    // Ida e volta preservam todos os atributos, inclusive os opcionais preenchidos
    @Test
    void roundTripKeepsAllFields() {
        Account account = Account.restore(ID, AccountType.EMPLOYEE, HASH, false, 3,
            UPDATED.plusSeconds(900), CREATED, UPDATED);

        AccountJpaEntity entity = mapper.toNewEntity(account);
        Account back = mapper.toDomain(entity);

        assertThat(entity.getId()).isEqualTo("123456789");
        assertThat(entity.getEmployeeId()).isEqualTo("123456789");
        assertThat(entity.isNew()).isTrue();
        assertThat(back.id()).isEqualTo(ID);
        assertThat(back.type()).isEqualTo(AccountType.EMPLOYEE);
        assertThat(back.passwordHash()).contains(HASH);
        assertThat(back.passwordChangeRequired()).isFalse();
        assertThat(back.failedAttempts()).isEqualTo(3);
        assertThat(back.lockedUntil()).contains(UPDATED.plusSeconds(900));
        assertThat(back.createdAt()).isEqualTo(CREATED);
        assertThat(back.updatedAt()).isEqualTo(UPDATED);
    }

    // Conta sem senha utilizável: hash e fim de bloqueio nulos na entidade e ausentes de volta
    @Test
    void roundTripWithoutPasswordOrLock() {
        Account account = Account.restore(ID, AccountType.EMPLOYEE, null, true, 0, null, CREATED, CREATED);

        AccountJpaEntity entity = mapper.toExistingEntity(account);
        Account back = mapper.toDomain(entity);

        assertThat(entity.getPasswordHash()).isNull();
        assertThat(entity.getLockedUntil()).isNull();
        assertThat(entity.isNew()).isFalse();
        assertThat(back.passwordHash()).isEmpty();
        assertThat(back.lockedUntil()).isEmpty();
        assertThat(back.passwordChangeRequired()).isTrue();
    }

    // ADMIN não tem funcionário: employee_id nulo (ck_accounts_employee_link)
    @Test
    void adminHasNoEmployeeId() {
        AccountJpaEntity entity = mapper.toNewEntity(Account.newAdmin(ID, HASH, CREATED));

        assertThat(entity.getType()).isEqualTo(AccountType.ADMIN);
        assertThat(entity.getEmployeeId()).isNull();
        assertThat(mapper.toDomain(entity).type()).isEqualTo(AccountType.ADMIN);
    }

    // O toString da entidade não expõe o hash (R002-24 CA-03)
    @Test
    void entityToStringHidesHash() {
        assertThat(mapper.toNewEntity(Account.newAdmin(ID, HASH, CREATED)).toString())
            .doesNotContain(HASH.value());
    }

    // Atualização: só o estado mutável é copiado sobre a entidade gerenciada
    @Test
    void copyMutableStateFromUpdatesOnlyMutableFields() {
        AccountJpaEntity managed = mapper.toExistingEntity(Account.restore(ID, AccountType.EMPLOYEE, null, true, 0, null, CREATED, CREATED));
        Account changed = Account.restore(ID, AccountType.EMPLOYEE, HASH, false, 2, null, CREATED, UPDATED);

        managed.copyMutableStateFrom(mapper.toExistingEntity(changed));

        assertThat(managed.getPasswordHash()).isEqualTo(HASH.value());
        assertThat(managed.isPasswordChangeRequired()).isFalse();
        assertThat(managed.getFailedAttempts()).isEqualTo(2);
        assertThat(managed.getUpdatedAt()).isEqualTo(UPDATED);
        assertThat(managed.getCreatedAt()).isEqualTo(CREATED);
    }
}
