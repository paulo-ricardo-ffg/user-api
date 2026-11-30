package com.user.userapi.application.account.port.out;

import com.user.userapi.domain.account.RefreshTokenEntry;
import com.user.userapi.domain.account.RefreshTokenHash;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.account.Session;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Instant;
import java.util.Optional;

public interface SessionRepository {

    void insert(Session session);

    Optional<Session> findById(SessionId id);

    /** Revoga a sessão só se ainda não estiver revogada; {@code true} quando esta chamada a revogou. */
    boolean revoke(SessionId id, RevocationReason reason, Instant now);

    /** Revoga todas as sessões ainda não revogadas da conta; devolve quantas foram revogadas. */
    int revokeAllActiveByAccount(EmployeeId accountId, RevocationReason reason, Instant now);

    void addRefreshToken(SessionId sessionId, RefreshTokenHash hash, Instant issuedAt);

    Optional<RefreshTokenEntry> findRefreshToken(RefreshTokenHash hash);

    /**
     * Atualização condicional: marca o token como usado só se ainda não estiver. {@code true} apenas para a
     * requisição que marcou primeiro (R002-13).
     */
    boolean markRefreshTokenUsed(RefreshTokenHash hash, Instant now);
}
