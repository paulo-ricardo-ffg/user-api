package com.user.userapi.application.account.service;

import com.user.userapi.application.account.InvalidCredentialsException;
import com.user.userapi.application.account.IssuedTokens;
import com.user.userapi.application.account.LoginCommand;
import com.user.userapi.application.account.port.in.LoginUseCase;
import com.user.userapi.application.account.port.out.AccessTokenIssuer;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.account.port.out.RefreshTokenGenerator;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.FailedAttemptOutcome;
import com.user.userapi.domain.account.LoginEligibility;
import com.user.userapi.domain.account.PasswordPolicy;
import com.user.userapi.domain.account.RefreshTokenHash;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.account.Session;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Login por funcional e senha (R002-05, R002-06, R002-07, R002-09, R002-20).
 * <p>
 * Toda falha termina na mesma {@link InvalidCredentialsException}, e todo caminho de falha passa por uma verificação
 * de hash, real ou fictícia, para não revelar o motivo pelo tempo de resposta. A contagem de tentativas, o bloqueio e
 * a revogação das sessões são confirmados na transação; a exceção só é lançada depois dela ("grava e depois lança").
 */
public class LoginService implements LoginUseCase {

    private static final Logger LOG = System.getLogger(LoginService.class.getName());

    private final AccountRepository accountRepository;
    private final EmployeeRepository employeeRepository;
    private final SessionRepository sessionRepository;
    private final PasswordHasher passwordHasher;
    private final RefreshTokenGenerator refreshTokenGenerator;
    private final AccessTokenIssuer accessTokenIssuer;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    public LoginService(AccountRepository accountRepository, EmployeeRepository employeeRepository,
                        SessionRepository sessionRepository, PasswordHasher passwordHasher,
                        RefreshTokenGenerator refreshTokenGenerator, AccessTokenIssuer accessTokenIssuer,
                        TransactionRunner transactionRunner, Clock clock) {
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository");
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.sessionRepository = Objects.requireNonNull(sessionRepository, "sessionRepository");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.refreshTokenGenerator = Objects.requireNonNull(refreshTokenGenerator, "refreshTokenGenerator");
        this.accessTokenIssuer = Objects.requireNonNull(accessTokenIssuer, "accessTokenIssuer");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public IssuedTokens login(LoginCommand command) {
        Objects.requireNonNull(command, "command");
        Instant now = Instant.now(clock);
        // Senha ausente é tratada como texto vazio: fora da política, nunca confere.
        String password = command.password() == null ? "" : command.password();

        if (!EmployeeId.isValid(command.id())) {
            passwordHasher.verifyAgainstDummy(password);
            throw new InvalidCredentialsException();
        }
        EmployeeId id = EmployeeId.of(command.id());

        LoginOutcome outcome = transactionRunner.inTransaction(() -> attempt(id, password, now));

        // A partir daqui a transação já foi confirmada.
        return switch (outcome) {
            case LoginOutcome.Success success -> success.tokens();
            case LoginOutcome.Failure failure -> throw new InvalidCredentialsException();
            case LoginOutcome.Locked locked -> {
                LOG.log(Level.WARNING, "Conta {0} bloqueada por 15 minutos.", locked.accountId().value());
                throw new InvalidCredentialsException();
            }
        };
    }

    private LoginOutcome attempt(EmployeeId id, String password, Instant now) {
        Optional<Account> found = accountRepository.findByIdForUpdate(id);
        if (found.isEmpty()) {
            passwordHasher.verifyAgainstDummy(password);
            return new LoginOutcome.Failure();
        }
        Account account = found.get();

        // Inelegível (bloqueada, inativa, sem senha): não verifica a senha real nem conta tentativa (R002-20 CA-07).
        if (account.loginEligibility(isHolderActive(account), now) != LoginEligibility.ELIGIBLE) {
            passwordHasher.verifyAgainstDummy(password);
            return new LoginOutcome.Failure();
        }

        if (!passwordMatches(account, password)) {
            FailedAttemptOutcome result = account.registerFailedAttempt(now);
            accountRepository.update(account);
            if (result == FailedAttemptOutcome.LOCKED) {
                // Qualquer bloqueio revoga todas as sessões da conta (Dúvida 5 = B).
                sessionRepository.revokeAllActiveByAccount(id, RevocationReason.ACCOUNT_LOCKED, now);
                return new LoginOutcome.Locked(id);
            }
            return new LoginOutcome.Failure();
        }

        account.registerSuccessfulAuthentication(now);
        accountRepository.update(account);
        return new LoginOutcome.Success(openSession(account, now));
    }

    private boolean isHolderActive(Account account) {
        if (account.type() == AccountType.ADMIN) {
            return true;
        }
        return employeeRepository.findById(account.id()).map(Employee::isActive).orElse(false);
    }

    /**
     * Senha fora da política (inclusive acima de 72 bytes) não chega ao hasher real: nenhuma senha gravada viola a
     * política, então ela é certamente errada e conta como tentativa (R002-06 CA-04).
     */
    private boolean passwordMatches(Account account, String password) {
        if (!PasswordPolicy.isValid(password)) {
            passwordHasher.verifyAgainstDummy(password);
            return false;
        }
        return passwordHasher.matches(password, account.passwordHash().orElseThrow());
    }

    private IssuedTokens openSession(Account account, Instant now) {
        Session session = Session.open(SessionId.newRandom(), account.id(), now);
        sessionRepository.insert(session);
        String refreshToken = refreshTokenGenerator.generate();
        sessionRepository.addRefreshToken(session.id(), RefreshTokenHash.of(refreshToken), now);
        Instant accessTokenExpiry = session.accessTokenExpiry(now);
        String accessToken = accessTokenIssuer.issue(account.id(), session.id(), now, accessTokenExpiry);
        return new IssuedTokens(accessToken, accessTokenExpiry, refreshToken, session.expiresAt(),
            account.passwordChangeRequired());
    }

    /** Resultado do bloco transacional; a exceção correspondente é lançada só depois do commit. */
    private sealed interface LoginOutcome {

        record Success(IssuedTokens tokens) implements LoginOutcome {
        }

        record Failure() implements LoginOutcome {
        }

        record Locked(EmployeeId accountId) implements LoginOutcome {
        }
    }
}
