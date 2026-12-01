package com.user.userapi.application.employee.service;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.account.port.out.TemporaryPasswordGenerator;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.employee.AccessDecisions;
import com.user.userapi.application.employee.EmployeeAccountMissingException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.authorization.EmployeeAccessPolicy;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeAlreadyActiveException;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Reativação de um funcionário excluído (R003-12), numa transação.
 * <p>
 * Ordem: carregar o funcionário travado em qualquer situação (lock de linha; 404 se ausente) → política (404/403)
 * → já ativo → 409 → conta travada (ausente → {@link EmployeeAccountMissingException}, nada gravado) → senha
 * temporária e hash, só depois da autorização → reativa (colisão de versão → 409) → grava a conta com troca
 * obrigatória, contagem e bloqueio zerados (Dúvida 6) → registro de auditoria (R004-01, R004-03). As sessões
 * anteriores à exclusão continuam revogadas (R003-12 CA-08). As travas seguem a ordem funcionário → conta, a mesma
 * da redefinição de senha, para não haver deadlock entre as duas operações (design 003, achado E1).
 */
public class ReactivateEmployeeService implements ReactivateEmployeeUseCase {

    private final EmployeeRepository employeeRepository;
    private final AccountRepository accountRepository;
    private final TemporaryPasswordGenerator temporaryPasswordGenerator;
    private final PasswordHasher passwordHasher;
    private final TransactionRunner transactionRunner;
    private final AuditTrail auditTrail;
    private final Clock clock;

    public ReactivateEmployeeService(EmployeeRepository employeeRepository, AccountRepository accountRepository,
                                     TemporaryPasswordGenerator temporaryPasswordGenerator,
                                     PasswordHasher passwordHasher, TransactionRunner transactionRunner,
                                     AuditTrail auditTrail, Clock clock) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository");
        this.temporaryPasswordGenerator =
            Objects.requireNonNull(temporaryPasswordGenerator, "temporaryPasswordGenerator");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
        this.auditTrail = Objects.requireNonNull(auditTrail, "auditTrail");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public EmployeeWithTemporaryPassword reactivate(AuthenticatedUser actor, String id) {
        Objects.requireNonNull(actor, "actor");
        if (!EmployeeId.isValid(id)) {
            throw new EmployeeNotFoundException();
        }
        EmployeeId employeeId = EmployeeId.of(id);

        return transactionRunner.inTransaction(() -> {
            // Trava o funcionário antes da conta, na mesma ordem da redefinição de senha, para que as duas operações
            // concorrentes sobre o mesmo alvo nunca entrem em deadlock (design 003, achado E1).
            Employee employee = employeeRepository.findByIdForUpdate(employeeId)
                .orElseThrow(EmployeeNotFoundException::new);
            AccessDecisions.enforce(EmployeeAccessPolicy.decideReactivate(actor.actor(), employee));
            if (employee.isActive()) {
                throw new EmployeeAlreadyActiveException();
            }
            Account account = accountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(EmployeeAccountMissingException::new);

            TemporaryPassword temporaryPassword = temporaryPasswordGenerator.generate();
            PasswordHash temporaryHash = passwordHasher.hash(temporaryPassword.value());
            Instant now = Instant.now(clock);

            employee.reactivate(now);
            Employee saved = employeeRepository.update(employee);
            account.resetPassword(temporaryHash, now);
            accountRepository.update(account);
            // Último passo da transação; só a situação, sem a senha temporária (R004-02 CA-04, R004-04).
            auditTrail.append(AuditRecord.employeeReactivated(actor.auditActor(), employeeId, now));
            return new EmployeeWithTemporaryPassword(saved, temporaryPassword);
        });
    }
}
