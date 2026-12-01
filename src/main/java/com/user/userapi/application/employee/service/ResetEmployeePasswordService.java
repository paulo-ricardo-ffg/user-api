package com.user.userapi.application.employee.service;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.account.port.out.TemporaryPasswordGenerator;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.employee.AccessDecisions;
import com.user.userapi.application.employee.EmployeeAccountMissingException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.authorization.EmployeeAccessPolicy;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Redefinição da senha de outra pessoa (R003-13), numa transação.
 * <p>
 * Ordem: carregar o alvo travado (lock de linha, {@code PESSIMISTIC_WRITE}, gera {@code FOR NO KEY UPDATE}; 404 se
 * ausente ou inativo) → política (404 se não visível; 403 se vê e não gerencia, inclusive si mesmo) → conta travada
 * (mesmo lock de linha; ausente → {@link EmployeeAccountMissingException}, nada gravado) → senha temporária e hash,
 * só depois da autorização → troca obrigatória, contagem e bloqueio zerados (Dúvida 6) →
 * revoga todas as sessões do alvo com {@code PASSWORD_RESET}. O alvo nunca é o ator, então as sessões de quem
 * executa continuam válidas (R003-13 CA-07). O registro de auditoria é o último passo da transação (R004-01,
 * R004-03).
 */
public class ResetEmployeePasswordService implements ResetEmployeePasswordUseCase {

    private final EmployeeRepository employeeRepository;
    private final AccountRepository accountRepository;
    private final SessionRepository sessionRepository;
    private final TemporaryPasswordGenerator temporaryPasswordGenerator;
    private final PasswordHasher passwordHasher;
    private final TransactionRunner transactionRunner;
    private final AuditTrail auditTrail;
    private final Clock clock;

    public ResetEmployeePasswordService(EmployeeRepository employeeRepository, AccountRepository accountRepository,
                                        SessionRepository sessionRepository,
                                        TemporaryPasswordGenerator temporaryPasswordGenerator,
                                        PasswordHasher passwordHasher, TransactionRunner transactionRunner,
                                        AuditTrail auditTrail, Clock clock) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository");
        this.sessionRepository = Objects.requireNonNull(sessionRepository, "sessionRepository");
        this.temporaryPasswordGenerator =
            Objects.requireNonNull(temporaryPasswordGenerator, "temporaryPasswordGenerator");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
        this.auditTrail = Objects.requireNonNull(auditTrail, "auditTrail");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public EmployeeWithTemporaryPassword resetPassword(AuthenticatedUser actor, String id) {
        Objects.requireNonNull(actor, "actor");
        if (!EmployeeId.isValid(id)) {
            throw new EmployeeNotFoundException();
        }
        EmployeeId employeeId = EmployeeId.of(id);

        return transactionRunner.inTransaction(() -> {
            // Leitura com lock de linha: a redefinição não grava o funcionário, então a versão otimista não pegaria
            // um PATCH (cargo, departamento) ou DELETE concorrente; eles esperam o commit e a política decide sobre
            // o registro travado (design 003, "Trava do alvo na redefinição").
            Employee employee = employeeRepository.findByIdForUpdate(employeeId)
                .filter(Employee::isActive)
                .orElseThrow(EmployeeNotFoundException::new);
            AccessDecisions.enforce(EmployeeAccessPolicy.decidePasswordReset(actor.actor(), employee));
            Account account = accountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(EmployeeAccountMissingException::new);

            TemporaryPassword temporaryPassword = temporaryPasswordGenerator.generate();
            PasswordHash temporaryHash = passwordHasher.hash(temporaryPassword.value());
            Instant now = Instant.now(clock);

            account.resetPassword(temporaryHash, now);
            accountRepository.update(account);
            sessionRepository.revokeAllActiveByAccount(employeeId, RevocationReason.PASSWORD_RESET, now);
            // Último passo da transação; só a indicação da redefinição, sem valor (R004-02 CA-05, R004-04).
            auditTrail.append(AuditRecord.employeePasswordReset(actor.auditActor(), employeeId, now));
            return new EmployeeWithTemporaryPassword(employee, temporaryPassword);
        });
    }
}
