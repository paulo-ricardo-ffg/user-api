package com.user.userapi.application.account.service;

import com.user.userapi.application.account.InvalidRefreshTokenException;
import com.user.userapi.application.account.IssuedTokens;
import com.user.userapi.application.account.PasswordChangeRequiredException;
import com.user.userapi.application.account.port.in.RefreshSessionUseCase;
import com.user.userapi.application.account.port.out.AccessTokenIssuer;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.RefreshTokenGenerator;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.RefreshTokenEntry;
import com.user.userapi.domain.account.RefreshTokenHash;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.account.Session;
import com.user.userapi.domain.employee.Employee;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Rotação do refresh token (R002-10 a R002-13, R002-19 CA-04).
 * <p>
 * Reutilização de um token já trocado, inclusive pela requisição que perde uma rotação simultânea, revoga a sessão
 * inteira (Dúvida 3 = A). A revogação é confirmada na transação, e a exceção só é lançada depois dela.
 */
public class RefreshSessionService implements RefreshSessionUseCase {

    private final SessionRepository sessionRepository;
    private final AccountRepository accountRepository;
    private final EmployeeRepository employeeRepository;
    private final RefreshTokenGenerator refreshTokenGenerator;
    private final AccessTokenIssuer accessTokenIssuer;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    public RefreshSessionService(SessionRepository sessionRepository, AccountRepository accountRepository,
                                 EmployeeRepository employeeRepository, RefreshTokenGenerator refreshTokenGenerator,
                                 AccessTokenIssuer accessTokenIssuer, TransactionRunner transactionRunner,
                                 Clock clock) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository, "sessionRepository");
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository");
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.refreshTokenGenerator = Objects.requireNonNull(refreshTokenGenerator, "refreshTokenGenerator");
        this.accessTokenIssuer = Objects.requireNonNull(accessTokenIssuer, "accessTokenIssuer");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public IssuedTokens refresh(String refreshToken) {
        if (refreshToken == null) {
            throw new InvalidRefreshTokenException();
        }
        Instant now = Instant.now(clock);
        RefreshTokenHash hash = RefreshTokenHash.of(refreshToken);

        RefreshOutcome outcome = transactionRunner.inTransaction(() -> rotate(hash, now));

        // A partir daqui a transação já foi confirmada.
        return switch (outcome) {
            case RefreshOutcome.Success success -> success.tokens();
            case RefreshOutcome.Invalid invalid -> throw new InvalidRefreshTokenException();
            case RefreshOutcome.PasswordChangeRequired required -> throw new PasswordChangeRequiredException();
        };
    }

    private RefreshOutcome rotate(RefreshTokenHash hash, Instant now) {
        Optional<RefreshTokenEntry> foundEntry = sessionRepository.findRefreshToken(hash);
        if (foundEntry.isEmpty()) {
            return new RefreshOutcome.Invalid();
        }
        RefreshTokenEntry entry = foundEntry.get();
        Optional<Session> foundSession = sessionRepository.findById(entry.sessionId());
        if (foundSession.isEmpty()) {
            return new RefreshOutcome.Invalid();
        }
        Session session = foundSession.get();

        if (entry.isUsed()) {
            // Token já trocado: reutilização revoga a sessão inteira (R002-12 CA-01).
            sessionRepository.revoke(session.id(), RevocationReason.REFRESH_REUSE, now);
            return new RefreshOutcome.Invalid();
        }
        if (!session.isActiveAt(now)) {
            return new RefreshOutcome.Invalid();
        }
        Optional<Account> account = accountRepository.findById(session.accountId());
        if (account.isEmpty() || !isHolderActive(account.get())) {
            return new RefreshOutcome.Invalid();
        }
        if (account.get().passwordChangeRequired()) {
            // Sem girar o token: o usuário faz login de novo (R002-19 CA-04, Dúvida 7 = B).
            return new RefreshOutcome.PasswordChangeRequired();
        }

        if (!sessionRepository.markRefreshTokenUsed(hash, now)) {
            // Outra requisição girou o mesmo token ao mesmo tempo: tratada como reutilização (R002-13 CA-02).
            sessionRepository.revoke(session.id(), RevocationReason.REFRESH_REUSE, now);
            return new RefreshOutcome.Invalid();
        }

        String newRefreshToken = refreshTokenGenerator.generate();
        sessionRepository.addRefreshToken(session.id(), RefreshTokenHash.of(newRefreshToken), now);
        Instant accessTokenExpiry = session.accessTokenExpiry(now);
        String accessToken = accessTokenIssuer.issue(session.accountId(), session.id(), now, accessTokenExpiry);
        return new RefreshOutcome.Success(new IssuedTokens(accessToken, accessTokenExpiry, newRefreshToken,
            session.expiresAt(), account.get().passwordChangeRequired()));
    }

    private boolean isHolderActive(Account account) {
        if (account.type() == AccountType.ADMIN) {
            return true;
        }
        return employeeRepository.findById(account.id()).map(Employee::isActive).orElse(false);
    }

    /** Resultado do bloco transacional; a exceção correspondente é lançada só depois do commit. */
    private sealed interface RefreshOutcome {

        record Success(IssuedTokens tokens) implements RefreshOutcome {
        }

        record Invalid() implements RefreshOutcome {
        }

        record PasswordChangeRequired() implements RefreshOutcome {
        }
    }
}
