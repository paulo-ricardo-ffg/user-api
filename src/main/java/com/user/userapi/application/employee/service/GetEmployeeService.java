package com.user.userapi.application.employee.service;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.employee.AccessDecisions;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.authorization.EmployeeAccessPolicy;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import java.util.Objects;

/**
 * Consulta por funcional (R003-05). Formato inválido, inexistente (inclusive a funcional do ADMIN, que não é
 * funcionário), inativo e não visível recebem o mesmo {@link EmployeeNotFoundException} (R003-02 CA-04, CA-05;
 * R003-16 CA-01, CA-02). Leitura simples, sem transação.
 */
public class GetEmployeeService implements GetEmployeeUseCase {

    private final EmployeeRepository employeeRepository;

    public GetEmployeeService(EmployeeRepository employeeRepository) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
    }

    @Override
    public Employee get(AuthenticatedUser actor, String id) {
        Objects.requireNonNull(actor, "actor");
        if (!EmployeeId.isValid(id)) {
            throw new EmployeeNotFoundException();
        }
        Employee employee = employeeRepository.findById(EmployeeId.of(id))
            .filter(Employee::isActive)
            .orElseThrow(EmployeeNotFoundException::new);
        AccessDecisions.enforce(EmployeeAccessPolicy.decideView(actor.actor(), employee));
        return employee;
    }
}
