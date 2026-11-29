package com.user.userapi.application.employee.service;

import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.EmployeeIdGenerationException;
import com.user.userapi.application.employee.RegisterEmployeeCommand;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.InvalidEmployeeDataException;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

public class RegisterEmployeeService implements RegisterEmployeeUseCase {

    static final int MAX_ID_ATTEMPTS = 10;

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final EmployeeIdGenerator idGenerator;
    private final Clock clock;
    private final String emailDomain;

    public RegisterEmployeeService(EmployeeRepository employeeRepository, DepartmentRepository departmentRepository,
                                   EmployeeIdGenerator idGenerator, Clock clock, String emailDomain) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.departmentRepository = Objects.requireNonNull(departmentRepository, "departmentRepository");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.emailDomain = Objects.requireNonNull(emailDomain, "emailDomain");
    }

    @Override
    public Employee register(RegisterEmployeeCommand command) {
        Objects.requireNonNull(command, "command");
        Email email = Email.of(command.email(), emailDomain);
        Department department = new Department(command.department());

        if (!departmentRepository.existsByName(department.name())) {
            throw new InvalidEmployeeDataException("department", "Departamento não permitido.");
        }
        // Fase 3: a verificação de autorização entra aqui, antes de revelar que o e-mail já está em uso.
        if (employeeRepository.existsByEmail(email)) {
            throw new EmailAlreadyInUseException();
        }

        for (int attempt = 1; attempt <= MAX_ID_ATTEMPTS; attempt++) {
            EmployeeId id = idGenerator.next();
            if (employeeRepository.existsById(id)) {
                continue;
            }
            Employee employee = Employee.register(id, command.name(), email, department, command.role(),
                Instant.now(clock));
            try {
                return employeeRepository.saveNew(employee);
            } catch (EmployeeIdAlreadyExistsException collision) {
                // id ocupado por um cadastro concorrente: conta como tentativa; tenta outro id
            }
        }
        throw new EmployeeIdGenerationException();
    }
}
