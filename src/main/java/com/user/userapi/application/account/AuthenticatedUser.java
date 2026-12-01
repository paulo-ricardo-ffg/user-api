package com.user.userapi.application.account;

import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.audit.AuditActor;
import com.user.userapi.domain.authorization.Actor;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import java.util.Objects;

/**
 * Usuário autenticado, relido do banco a cada requisição (R002-14). Cargo e departamento vêm do funcionário e são
 * nulos para o ADMIN. Não carrega segredo, então o {@code toString()} padrão serve.
 */
public record AuthenticatedUser(EmployeeId accountId, SessionId sessionId, AccountType type, Role role,
                                Department department, boolean passwordChangeRequired) {

    public AuthenticatedUser {
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(type, "type");
        boolean hasEmployeeData = role != null && department != null;
        boolean hasNoEmployeeData = role == null && department == null;
        if (type == AccountType.EMPLOYEE && !hasEmployeeData) {
            throw new IllegalArgumentException("Conta EMPLOYEE exige cargo e departamento.");
        }
        if (type == AccountType.ADMIN && !hasNoEmployeeData) {
            throw new IllegalArgumentException("Conta ADMIN não tem cargo nem departamento.");
        }
    }

    /**
     * O ator da política de autorização, com o cargo e o departamento relidos do banco nesta requisição
     * (R003-01 CA-04, R003-15): ADMIN vira {@link Actor#admin}; EMPLOYEE, {@link Actor#employee}.
     */
    public Actor actor() {
        return type == AccountType.ADMIN ? Actor.admin(accountId) : Actor.employee(accountId, role, department);
    }

    /** O ator do registro de auditoria: funcional e tipo da conta, para ADMIN e EMPLOYEE (R004-02 CA-01, CA-06). */
    public AuditActor auditActor() {
        return new AuditActor(accountId, type);
    }
}
