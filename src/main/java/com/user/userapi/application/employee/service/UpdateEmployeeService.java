package com.user.userapi.application.employee.service;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.employee.AccessDecisions;
import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.UpdateEmployeeCommand;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.audit.EmployeeSnapshot;
import com.user.userapi.domain.authorization.EmployeeAccessPolicy;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeField;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeUpdate;
import com.user.userapi.domain.employee.InvalidEmployeeDataException;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

/**
 * Alteração parcial de funcionário (R003-08 a R003-10), numa transação.
 * <p>
 * Ordem (R003-03): carregar o alvo (404 se ausente ou inativo) → política (404 se não visível, 403 se algum campo que
 * muda é proibido) → departamento novo existe (400, defesa) → e-mail novo livre (409) → grava só os campos que mudam.
 * Sem mudança, devolve o registro sem gravar (data e versão intactas; Dúvida 4). Um campo proibido rejeita a
 * requisição inteira, porque nada é aplicado antes da política (R003-10 CA-01). Mudança de cargo ou departamento não
 * revoga sessões: a próxima requisição já relê os valores do banco (Dúvida 5, R003-15). Com mudança, o registro de
 * auditoria (só os campos alterados, com anterior e novo) é o último passo da transação (R004-02 CA-02, R004-03).
 */
public class UpdateEmployeeService implements UpdateEmployeeUseCase {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final TransactionRunner transactionRunner;
    private final AuditTrail auditTrail;
    private final Clock clock;
    private final String emailDomain;

    public UpdateEmployeeService(EmployeeRepository employeeRepository, DepartmentRepository departmentRepository,
                                 TransactionRunner transactionRunner, AuditTrail auditTrail, Clock clock,
                                 String emailDomain) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.departmentRepository = Objects.requireNonNull(departmentRepository, "departmentRepository");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
        this.auditTrail = Objects.requireNonNull(auditTrail, "auditTrail");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.emailDomain = Objects.requireNonNull(emailDomain, "emailDomain");
    }

    @Override
    public Employee update(AuthenticatedUser actor, String id, UpdateEmployeeCommand command) {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(command, "command");
        if (!EmployeeId.isValid(id)) {
            throw new EmployeeNotFoundException();
        }
        EmployeeId employeeId = EmployeeId.of(id);
        // Conversão de formato (e-mail normalizado), antes de consultar o alvo: igual para qualquer alvo.
        EmployeeUpdate update = toUpdate(command);

        return transactionRunner.inTransaction(() -> {
            Employee employee = employeeRepository.findById(employeeId)
                .filter(Employee::isActive)
                .orElseThrow(EmployeeNotFoundException::new);
            AccessDecisions.enforce(EmployeeAccessPolicy.decideUpdate(actor.actor(), employee, update));

            Set<EmployeeField> changed = employee.changedFields(update);
            if (changed.contains(EmployeeField.DEPARTMENT)
                && !departmentRepository.existsByName(update.department().name())) {
                throw new InvalidEmployeeDataException("department", "Departamento não permitido.");
            }
            if (changed.contains(EmployeeField.EMAIL) && employeeRepository.existsByEmail(update.email())) {
                throw new EmailAlreadyInUseException();
            }
            if (changed.isEmpty()) {
                // Sem mudança efetiva: nada é gravado, nem auditoria (R004-06 CA-03).
                return employee;
            }

            // Foto "antes" depois da política e das verificações, antes dos métodos com intenção.
            EmployeeSnapshot before = EmployeeSnapshot.of(employee);
            Instant now = Instant.now(clock);
            if (changed.contains(EmployeeField.NAME)) {
                employee.rename(update.name(), now);
            }
            if (changed.contains(EmployeeField.EMAIL)) {
                employee.changeEmail(update.email(), now);
            }
            if (changed.contains(EmployeeField.DEPARTMENT)) {
                employee.transferTo(update.department(), now);
            }
            if (changed.contains(EmployeeField.ROLE)) {
                employee.changeRole(update.role(), now);
            }
            Employee saved = employeeRepository.update(employee);
            // Último passo da transação: a auditoria entra no mesmo commit (R004-03).
            auditTrail.append(AuditRecord.employeeUpdated(actor.auditActor(), before, EmployeeSnapshot.of(saved),
                now));
            return saved;
        });
    }

    private EmployeeUpdate toUpdate(UpdateEmployeeCommand command) {
        Email email = command.email() == null ? null : Email.of(command.email(), emailDomain);
        Department department = command.department() == null ? null : new Department(command.department());
        return new EmployeeUpdate(command.name(), email, department, command.role());
    }
}
