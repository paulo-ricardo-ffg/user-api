package com.user.userapi.application.employee.service;

import com.user.userapi.application.account.AccountIdAlreadyExistsException;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.EmployeeIdGenerationException;
import com.user.userapi.application.employee.RegisterEmployeeCommand;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.InvalidEmployeeDataException;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Cadastro de funcionário (spec 001), que agora cria também a conta {@code EMPLOYEE}, sem senha utilizável e com troca
 * obrigatória, na mesma transação (R002-02 CA-02).
 * <p>
 * A funcional precisa estar livre nas duas tabelas (R002-03 CA-01). Cada tentativa é uma transação própria: no
 * PostgreSQL, uma violação de restrição invalida a transação em curso, então a colisão na chave primária de
 * funcionários ou de contas desfaz a tentativa inteira e conta para o limite de 10 (R002-03 CA-03).
 */
public class RegisterEmployeeService implements RegisterEmployeeUseCase {

    static final int MAX_ID_ATTEMPTS = 10;

    private final EmployeeRepository employeeRepository;
    private final AccountRepository accountRepository;
    private final DepartmentRepository departmentRepository;
    private final EmployeeIdGenerator idGenerator;
    private final TransactionRunner transactionRunner;
    private final Clock clock;
    private final String emailDomain;

    public RegisterEmployeeService(EmployeeRepository employeeRepository, AccountRepository accountRepository,
                                   DepartmentRepository departmentRepository, EmployeeIdGenerator idGenerator,
                                   TransactionRunner transactionRunner, Clock clock, String emailDomain) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository");
        this.departmentRepository = Objects.requireNonNull(departmentRepository, "departmentRepository");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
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
            // Funcional livre nas duas tabelas: o ADMIN tem conta sem funcionário (R002-03 CA-01).
            if (employeeRepository.existsById(id) || accountRepository.existsById(id)) {
                continue;
            }
            Instant now = Instant.now(clock);
            Employee employee = Employee.register(id, command.name(), email, department, command.role(), now);
            try {
                return transactionRunner.inTransaction(() -> {
                    Employee saved = employeeRepository.saveNew(employee);
                    // Provisório (spec 003, lote 1): mantém a conta sem senha utilizável da spec 002 até a T08
                    // passar a gerar a senha temporária e usar Account.newEmployeeAccount(id, hash, now).
                    accountRepository.insert(
                        Account.restore(id, AccountType.EMPLOYEE, null, true, 0, null, now, now));
                    return saved;
                });
            } catch (EmployeeIdAlreadyExistsException | AccountIdAlreadyExistsException collision) {
                // Funcional ocupada por um cadastro concorrente: a transação foi desfeita; conta como tentativa.
            }
        }
        throw new EmployeeIdGenerationException();
    }
}
