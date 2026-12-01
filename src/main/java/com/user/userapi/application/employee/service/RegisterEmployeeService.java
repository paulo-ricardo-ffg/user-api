package com.user.userapi.application.employee.service;

import com.user.userapi.application.account.AccountIdAlreadyExistsException;
import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.account.port.out.TemporaryPasswordGenerator;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.employee.AccessDecisions;
import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.EmployeeIdGenerationException;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.RegisterEmployeeCommand;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.audit.EmployeeSnapshot;
import com.user.userapi.domain.authorization.EmployeeAccessPolicy;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.InvalidEmployeeDataException;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Cadastro de funcionário com autorização e senha temporária (R003-06, R003-07), criando a conta {@code EMPLOYEE}
 * na mesma transação (R002-02 CA-02), com o registro de auditoria como último passo dessa transação (R004-01,
 * R004-03). A colisão de funcional desfaz a tentativa antes da auditoria.
 * <p>
 * Ordem (R003-03): departamento existe (400) → política de criação (403) → e-mail livre (409) → senha temporária
 * gerada e com hash uma única vez, fora da transação → laço de funcional. Assim, uma criação proibida nunca revela
 * que o e-mail já existe (R003-03 CA-04), e o BCrypt não é gasto em requisição negada.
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
    private final TemporaryPasswordGenerator temporaryPasswordGenerator;
    private final PasswordHasher passwordHasher;
    private final TransactionRunner transactionRunner;
    private final AuditTrail auditTrail;
    private final Clock clock;
    private final String emailDomain;

    public RegisterEmployeeService(EmployeeRepository employeeRepository, AccountRepository accountRepository,
                                   DepartmentRepository departmentRepository, EmployeeIdGenerator idGenerator,
                                   TemporaryPasswordGenerator temporaryPasswordGenerator,
                                   PasswordHasher passwordHasher, TransactionRunner transactionRunner,
                                   AuditTrail auditTrail, Clock clock, String emailDomain) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository");
        this.departmentRepository = Objects.requireNonNull(departmentRepository, "departmentRepository");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.temporaryPasswordGenerator =
            Objects.requireNonNull(temporaryPasswordGenerator, "temporaryPasswordGenerator");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
        this.auditTrail = Objects.requireNonNull(auditTrail, "auditTrail");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.emailDomain = Objects.requireNonNull(emailDomain, "emailDomain");
    }

    @Override
    public EmployeeWithTemporaryPassword register(AuthenticatedUser actor, RegisterEmployeeCommand command) {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(command, "command");
        Email email = Email.of(command.email(), emailDomain);
        Department department = new Department(command.department());

        if (!departmentRepository.existsByName(department.name())) {
            throw new InvalidEmployeeDataException("department", "Departamento não permitido.");
        }
        if (command.role() == null) {
            throw new InvalidEmployeeDataException("role", "Campo obrigatório.");
        }
        // Autorização antes de revelar que o e-mail já está em uso (R003-03 CA-04).
        AccessDecisions.enforce(EmployeeAccessPolicy.decideCreate(actor.actor(), command.role(), department));
        if (employeeRepository.existsByEmail(email)) {
            throw new EmailAlreadyInUseException();
        }

        // Uma única senha para todas as tentativas de funcional: o BCrypt (~0,1 s) roda uma vez, fora da transação.
        TemporaryPassword temporaryPassword = temporaryPasswordGenerator.generate();
        PasswordHash temporaryHash = passwordHasher.hash(temporaryPassword.value());

        for (int attempt = 1; attempt <= MAX_ID_ATTEMPTS; attempt++) {
            EmployeeId id = idGenerator.next();
            // Funcional livre nas duas tabelas: o ADMIN tem conta sem funcionário (R002-03 CA-01).
            if (employeeRepository.existsById(id) || accountRepository.existsById(id)) {
                continue;
            }
            Instant now = Instant.now(clock);
            Employee employee = Employee.register(id, command.name(), email, department, command.role(), now);
            try {
                Employee saved = transactionRunner.inTransaction(() -> {
                    Employee inserted = employeeRepository.saveNew(employee);
                    accountRepository.insert(Account.newEmployeeAccount(id, temporaryHash, now));
                    // Último passo da transação: a auditoria entra no mesmo commit (R004-03).
                    auditTrail.append(AuditRecord.employeeCreated(actor.auditActor(), EmployeeSnapshot.of(inserted),
                        now));
                    return inserted;
                });
                return new EmployeeWithTemporaryPassword(saved, temporaryPassword);
            } catch (EmployeeIdAlreadyExistsException | AccountIdAlreadyExistsException collision) {
                // Funcional ocupada por um cadastro concorrente: a transação foi desfeita; conta como tentativa.
            }
        }
        throw new EmployeeIdGenerationException();
    }
}
