package com.user.userapi.domain.audit;

import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.employee.EmployeeId;

/**
 * Quem executou a operação: a funcional e o tipo da conta (R004-02 CA-01). O ADMIN entra com a própria funcional e o
 * tipo {@code ADMIN}, sem depender de {@code Employee} (R004-02 CA-06).
 */
public record AuditActor(EmployeeId id, AccountType type) {

    public AuditActor {
        if (id == null) {
            throw new InvalidAuditRecordException("actor.id", "A funcional do ator é obrigatória.");
        }
        if (type == null) {
            throw new InvalidAuditRecordException("actor.type", "O tipo da conta do ator é obrigatório.");
        }
    }
}
