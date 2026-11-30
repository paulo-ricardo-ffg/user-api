package com.user.userapi.application.employee.service;

import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Exclusão lógica de funcionário (spec 001), que agora revoga todas as sessões da conta na mesma transação
 * (R002-17 CA-01). Registros sem conta (sandbox) não têm sessões: a revogação afeta 0 linhas, sem erro.
 */
public class DeactivateEmployeeService implements DeactivateEmployeeUseCase {

    private final EmployeeRepository employeeRepository;
    private final SessionRepository sessionRepository;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    public DeactivateEmployeeService(EmployeeRepository employeeRepository, SessionRepository sessionRepository,
                                     TransactionRunner transactionRunner, Clock clock) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.sessionRepository = Objects.requireNonNull(sessionRepository, "sessionRepository");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void deactivate(String id) {
        if (!EmployeeId.isValid(id)) {
            throw new EmployeeNotFoundException();
        }
        EmployeeId employeeId = EmployeeId.of(id);
        Instant now = Instant.now(clock);

        transactionRunner.inTransaction(() -> {
            // Fase 3: a verificação de autorização entra aqui, antes de revelar se o funcionário existe.
            Employee employee = employeeRepository.findById(employeeId)
                .filter(Employee::isActive)
                .orElseThrow(EmployeeNotFoundException::new);

            employee.deactivate(now);
            employeeRepository.update(employee);
            sessionRepository.revokeAllActiveByAccount(employeeId, RevocationReason.EMPLOYEE_DEACTIVATED, now);
            return null;
        });
    }
}
