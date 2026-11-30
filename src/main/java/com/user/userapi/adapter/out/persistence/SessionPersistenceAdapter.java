package com.user.userapi.adapter.out.persistence;

import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.domain.account.RefreshTokenEntry;
import com.user.userapi.domain.account.RefreshTokenHash;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.account.Session;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link SessionRepository} com Spring Data JPA. Revogação e marcação de uso do refresh token são atualizações
 * condicionais no banco (R002-13, R002-15); os métodos de escrita entram na transação em curso ou abrem uma própria.
 */
@Component
public class SessionPersistenceAdapter implements SessionRepository {

    private final SessionJpaRepository sessions;
    private final RefreshTokenJpaRepository refreshTokens;
    private final SessionJpaMapper mapper;

    public SessionPersistenceAdapter(SessionJpaRepository sessions, RefreshTokenJpaRepository refreshTokens,
                                     SessionJpaMapper mapper) {
        this.sessions = Objects.requireNonNull(sessions, "sessions");
        this.refreshTokens = Objects.requireNonNull(refreshTokens, "refreshTokens");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    @Transactional
    public void insert(Session session) {
        sessions.saveAndFlush(mapper.toEntity(session));
    }

    @Override
    public Optional<Session> findById(SessionId id) {
        return sessions.findById(id.value()).map(mapper::toDomain);
    }

    @Override
    @Transactional
    public boolean revoke(SessionId id, RevocationReason reason, Instant now) {
        return sessions.revokeIfActive(id.value(), reason, now) > 0;
    }

    @Override
    @Transactional
    public int revokeAllActiveByAccount(EmployeeId accountId, RevocationReason reason, Instant now) {
        return sessions.revokeAllActiveByAccount(accountId.value(), reason, now);
    }

    @Override
    @Transactional
    public void addRefreshToken(SessionId sessionId, RefreshTokenHash hash, Instant issuedAt) {
        refreshTokens.saveAndFlush(mapper.toEntity(new RefreshTokenEntry(hash, sessionId, issuedAt, null)));
    }

    @Override
    public Optional<RefreshTokenEntry> findRefreshToken(RefreshTokenHash hash) {
        return refreshTokens.findById(hash.value()).map(mapper::toDomain);
    }

    @Override
    @Transactional
    public boolean markRefreshTokenUsed(RefreshTokenHash hash, Instant now) {
        return refreshTokens.markUsed(hash.value(), now) > 0;
    }
}
