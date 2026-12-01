package com.user.userapi.application.employee.service;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.employee.AccessDecisions;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.authorization.EmployeeAccessPolicy;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Exclusão lógica de funcionário (spec 001) com autorização (R003-11), que revoga todas as sessões da conta na mesma
 * transação (R002-17 CA-01). Ordem: carregar (404 se ausente ou inativo) → política (404 se não visível; 403 se vê e
 * não gerencia, inclusive si mesmo) → escrita. Registros sem conta (sandbox) não têm sessões: a revogação afeta
 * 0 linhas, sem erro. O registro de auditoria é o último passo da transação (R004-01, R004-03).
 */
public class DeactivateEmployeeService implements DeactivateEmployeeUseCase {

    private final EmployeeRepository employeeRepository;
    private final SessionRepository sessionRepository;
    private final TransactionRunner transactionRunner;
    private final AuditTrail auditTrail;
    private final Clock clock;

    public DeactivateEmployeeService(EmployeeRepository employeeRepository, SessionRepository sessionRepository,
                                     TransactionRunner transactionRunner, AuditTrail auditTrail, Clock clock) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.sessionRepository = Objects.requireNonNull(sessionRepository, "sessionRepository");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
        this.auditTrail = Objects.requireNonNull(auditTrail, "auditTrail");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void deactivate(AuthenticatedUser actor, String id) {
        Objects.requireNonNull(actor, "actor");
        if (!EmployeeId.isValid(id)) {
            throw new EmployeeNotFoundException();
        }
        EmployeeId employeeId = EmployeeId.of(id);
        Instant now = Instant.now(clock);

        transactionRunner.inTransaction(() -> {
            Employee employee = employeeRepository.findById(employeeId)
                .filter(Employee::isActive)
                .orElseThrow(EmployeeNotFoundException::new);
            AccessDecisions.enforce(EmployeeAccessPolicy.decideDeactivate(actor.actor(), employee));

            employee.deactivate(now);
            employeeRepository.update(employee);
            sessionRepository.revokeAllActiveByAccount(employeeId, RevocationReason.EMPLOYEE_DEACTIVATED, now);
            // Último passo da transação: a auditoria entra no mesmo commit (R004-03).
            auditTrail.append(AuditRecord.employeeDeleted(actor.auditActor(), employeeId, now));
            return null;
        });
    }
}
