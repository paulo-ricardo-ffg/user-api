package com.user.userapi.application.account.service;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.port.in.LogoutUseCase;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.domain.account.RevocationReason;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Logout (R002-15): revoga só a sessão do access token usado. As demais sessões da conta continuam válidas.
 * <p>
 * É uma única atualização condicional, sem transação explícita. Se a sessão já tiver sido revogada entre a
 * autenticação e esta chamada, nada muda e nenhuma exceção é lançada (idempotente).
 */
public class LogoutService implements LogoutUseCase {

    private final SessionRepository sessionRepository;
    private final Clock clock;

    public LogoutService(SessionRepository sessionRepository, Clock clock) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository, "sessionRepository");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void logout(AuthenticatedUser user) {
        Objects.requireNonNull(user, "user");
        Instant now = Instant.now(clock);
        // O retorno (revogou agora ou já estava revogada) não muda a resposta.
        sessionRepository.revoke(user.sessionId(), RevocationReason.LOGOUT, now);
    }
}
