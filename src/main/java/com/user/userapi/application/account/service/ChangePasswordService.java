package com.user.userapi.application.account.service;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.ChangePasswordCommand;
import com.user.userapi.application.account.CurrentPasswordMismatchException;
import com.user.userapi.application.account.InvalidNewPasswordException;
import com.user.userapi.application.account.SessionNoLongerValidException;
import com.user.userapi.application.account.port.in.ChangePasswordUseCase;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.FailedAttemptOutcome;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.account.PasswordPolicy;
import com.user.userapi.domain.account.PasswordRuleViolation;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.account.Session;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Troca da própria senha (R002-16, R002-18, R002-20).
 * <p>
 * Senha atual errada conta como tentativa para o bloqueio, igual ao login; na 5ª falha a conta é bloqueada e todas as
 * sessões são revogadas (R002-20 CA-04, CA-09), mas a resposta continua sendo o mesmo 400 (R002-20 CA-10). Na troca
 * bem-sucedida, todas as sessões da conta são revogadas, inclusive a usada na troca (R002-16 CA-02). As gravações são
 * confirmadas na transação, e a exceção só é lançada depois dela ("grava e depois lança").
 */
public class ChangePasswordService implements ChangePasswordUseCase {

    private static final Logger LOG = System.getLogger(ChangePasswordService.class.getName());

    private final AccountRepository accountRepository;
    private final EmployeeRepository employeeRepository;
    private final SessionRepository sessionRepository;
    private final PasswordHasher passwordHasher;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    public ChangePasswordService(AccountRepository accountRepository, EmployeeRepository employeeRepository,
                                 SessionRepository sessionRepository, PasswordHasher passwordHasher,
                                 TransactionRunner transactionRunner, Clock clock) {
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository");
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.sessionRepository = Objects.requireNonNull(sessionRepository, "sessionRepository");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void changePassword(AuthenticatedUser user, ChangePasswordCommand command) {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(command, "command");
        Instant now = Instant.now(clock);
        // Senha atual ausente é tratada como texto vazio: fora da política, nunca confere.
        String currentPassword = command.currentPassword() == null ? "" : command.currentPassword();
        String newPassword = command.newPassword();

        ChangeOutcome outcome = transactionRunner.inTransaction(
            () -> attempt(user, currentPassword, newPassword, now));

        // A partir daqui a transação já foi confirmada.
        switch (outcome) {
            case ChangeOutcome.Success success -> {
                // Nada a fazer: senha trocada e sessões revogadas.
            }
            case ChangeOutcome.SessionInvalid invalid -> throw new SessionNoLongerValidException();
            case ChangeOutcome.CurrentPasswordMismatch mismatch -> {
                if (mismatch.locked()) {
                    LOG.log(Level.WARNING, "Conta {0} bloqueada por 15 minutos.", user.accountId().value());
                }
                throw new CurrentPasswordMismatchException();
            }
            case ChangeOutcome.NewPasswordInvalid invalid -> throw InvalidNewPasswordException.violating(
                invalid.violations());
            case ChangeOutcome.NewPasswordSameAsCurrent same -> throw InvalidNewPasswordException.sameAsCurrent();
        }
    }

    private ChangeOutcome attempt(AuthenticatedUser user, String currentPassword, String newPassword, Instant now) {
        EmployeeId id = user.accountId();
        Optional<Account> foundAccount = accountRepository.findByIdForUpdate(id);
        Optional<Session> foundSession = sessionRepository.findById(user.sessionId());
        // Cobre a corrida com bloqueio, logout ou exclusão entre o filtro de autenticação e este caso de uso.
        if (foundAccount.isEmpty() || foundSession.isEmpty() || !foundSession.get().isActiveAt(now)
            || !foundSession.get().accountId().equals(id)) {
            return new ChangeOutcome.SessionInvalid();
        }
        Account account = foundAccount.get();
        // Funcionário excluído cuja sessão ainda não foi revogada: 401 sem contar tentativa (R002-16 CA-08).
        // O ADMIN não tem registro de funcionário e não passa por esta checagem.
        if (account.type() == AccountType.EMPLOYEE
            && !employeeRepository.findById(id).map(Employee::isActive).orElse(false)) {
            return new ChangeOutcome.SessionInvalid();
        }
        // Defesa: estados que não deveriam coexistir com uma sessão ativa (todo bloqueio revoga as sessões, e conta
        // sem senha utilizável não faz login). Nenhuma tentativa é contada.
        if (account.isLockedAt(now) || account.passwordHash().isEmpty()) {
            return new ChangeOutcome.SessionInvalid();
        }
        PasswordHash currentHash = account.passwordHash().get();

        if (!currentPasswordMatches(currentPassword, currentHash)) {
            FailedAttemptOutcome result = account.registerFailedAttempt(now);
            accountRepository.update(account);
            boolean locked = result == FailedAttemptOutcome.LOCKED;
            if (locked) {
                // Qualquer bloqueio revoga todas as sessões da conta (R002-20 CA-09, Dúvida 5 = B).
                sessionRepository.revokeAllActiveByAccount(id, RevocationReason.ACCOUNT_LOCKED, now);
            }
            return new ChangeOutcome.CurrentPasswordMismatch(locked);
        }

        List<PasswordRuleViolation> violations = PasswordPolicy.violationsOf(newPassword);
        if (!violations.isEmpty()) {
            return new ChangeOutcome.NewPasswordInvalid(violations);
        }
        // A senha atual estava certa: não conta tentativa e, como a troca não foi concluída, não zera a contagem.
        if (passwordHasher.matches(newPassword, currentHash)) {
            return new ChangeOutcome.NewPasswordSameAsCurrent();
        }

        account.changePassword(passwordHasher.hash(newPassword), now);
        accountRepository.update(account);
        sessionRepository.revokeAllActiveByAccount(id, RevocationReason.PASSWORD_CHANGED, now);
        return new ChangeOutcome.Success();
    }

    /**
     * Senha atual fora da política não chega ao hasher real (nenhuma senha gravada viola a política, então ela é
     * certamente errada); a verificação fictícia mantém o tempo de resposta parecido.
     */
    private boolean currentPasswordMatches(String currentPassword, PasswordHash currentHash) {
        if (!PasswordPolicy.isValid(currentPassword)) {
            passwordHasher.verifyAgainstDummy(currentPassword);
            return false;
        }
        return passwordHasher.matches(currentPassword, currentHash);
    }

    /** Resultado do bloco transacional; a exceção correspondente é lançada só depois do commit. */
    private sealed interface ChangeOutcome {

        record Success() implements ChangeOutcome {
        }

        record SessionInvalid() implements ChangeOutcome {
        }

        record CurrentPasswordMismatch(boolean locked) implements ChangeOutcome {
        }

        record NewPasswordInvalid(List<PasswordRuleViolation> violations) implements ChangeOutcome {
        }

        record NewPasswordSameAsCurrent() implements ChangeOutcome {
        }
    }
}
