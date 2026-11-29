package com.user.userapi.application.employee.service;

import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

public class DeactivateEmployeeService implements DeactivateEmployeeUseCase {

    private final EmployeeRepository employeeRepository;
    private final Clock clock;

    public DeactivateEmployeeService(EmployeeRepository employeeRepository, Clock clock) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void deactivate(String id) {
        if (!EmployeeId.isValid(id)) {
            throw new EmployeeNotFoundException();
        }
        // Fase 3: a verificação de autorização entra aqui, antes de revelar se o funcionário existe.
        Employee employee = employeeRepository.findById(EmployeeId.of(id))
            .filter(Employee::isActive)
            .orElseThrow(EmployeeNotFoundException::new);

        employee.deactivate(Instant.now(clock));
        employeeRepository.update(employee);
    }
}
