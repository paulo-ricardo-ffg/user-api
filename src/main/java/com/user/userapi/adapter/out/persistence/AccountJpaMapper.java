package com.user.userapi.adapter.out.persistence;

import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.employee.EmployeeId;
import org.springframework.stereotype.Component;

/**
 * Converte entre o agregado {@link Account} e a entidade JPA. A reconstrução passa por {@link Account#restore}, então
 * as invariantes do domínio são verificadas de novo na leitura.
 */
@Component
public class AccountJpaMapper {

    /** Entidade nova, para inserção ({@code persist}). */
    public AccountJpaEntity toNewEntity(Account account) {
        return toEntity(account, true);
    }

    /** Estado de uma conta já existente, para copiar sobre a entidade gerenciada. */
    public AccountJpaEntity toExistingEntity(Account account) {
        return toEntity(account, false);
    }

    private static AccountJpaEntity toEntity(Account account, boolean isNew) {
        String id = account.id().value();
        // A coluna employee_id repete a funcional nas contas EMPLOYEE e é nula no ADMIN (ck_accounts_employee_link).
        String employeeId = account.type() == AccountType.EMPLOYEE ? id : null;
        return new AccountJpaEntity(
            id,
            account.type(),
            employeeId,
            account.passwordHash().map(PasswordHash::value).orElse(null),
            account.passwordChangeRequired(),
            account.failedAttempts(),
            account.lockedUntil().orElse(null),
            account.createdAt(),
            account.updatedAt(),
            isNew);
    }

    public Account toDomain(AccountJpaEntity entity) {
        return Account.restore(
            EmployeeId.of(entity.getId()),
            entity.getType(),
            entity.getPasswordHash() == null ? null : new PasswordHash(entity.getPasswordHash()),
            entity.isPasswordChangeRequired(),
            entity.getFailedAttempts(),
            entity.getLockedUntil(),
            entity.getCreatedAt(),
            entity.getUpdatedAt());
    }
}
