package com.user.userapi.adapter.out.persistence;

import com.user.userapi.domain.account.RefreshTokenEntry;
import com.user.userapi.domain.account.RefreshTokenHash;
import com.user.userapi.domain.account.Session;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import org.springframework.stereotype.Component;

/**
 * Converte sessões e refresh tokens entre o domínio e as entidades JPA. A reconstrução passa pelos construtores e
 * fábricas do domínio, que revalidam as invariantes.
 */
@Component
public class SessionJpaMapper {

    public SessionJpaEntity toEntity(Session session) {
        return new SessionJpaEntity(
            session.id().value(),
            session.accountId().value(),
            session.startedAt(),
            session.expiresAt(),
            session.revokedAt().orElse(null),
            session.revocationReason().orElse(null));
    }

    public Session toDomain(SessionJpaEntity entity) {
        return Session.restore(
            new SessionId(entity.getId()),
            EmployeeId.of(entity.getAccountId()),
            entity.getStartedAt(),
            entity.getExpiresAt(),
            entity.getRevokedAt(),
            entity.getRevocationReason());
    }

    public RefreshTokenJpaEntity toEntity(RefreshTokenEntry entry) {
        return new RefreshTokenJpaEntity(entry.hash().value(), entry.sessionId().value(), entry.issuedAt(),
            entry.usedAt());
    }

    public RefreshTokenEntry toDomain(RefreshTokenJpaEntity entity) {
        return new RefreshTokenEntry(new RefreshTokenHash(entity.getId()), new SessionId(entity.getSessionId()),
            entity.getIssuedAt(), entity.getUsedAt());
    }
}
