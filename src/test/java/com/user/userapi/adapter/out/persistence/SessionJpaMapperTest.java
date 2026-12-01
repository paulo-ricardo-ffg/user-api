package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.domain.account.RefreshTokenEntry;
import com.user.userapi.domain.account.RefreshTokenHash;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.account.Session;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Conversão de sessões e refresh tokens entre o domínio e as entidades JPA, sem banco. */
class SessionJpaMapperTest {

    private static final Instant STARTED = Instant.parse("2026-11-30T10:00:00Z");
    private static final EmployeeId ACCOUNT = EmployeeId.of("123456789");

    private final SessionJpaMapper mapper = new SessionJpaMapper();

    // Ida e volta preservam todos os atributos, inclusive a revogação
    @Test
    void roundTripKeepsAllFields() {
        Session session = Session.open(SessionId.newRandom(), ACCOUNT, STARTED);
        session.revoke(RevocationReason.PASSWORD_CHANGED, STARTED.plusSeconds(60));

        Session back = mapper.toDomain(mapper.toEntity(session));

        assertThat(back.id()).isEqualTo(session.id());
        assertThat(back.accountId()).isEqualTo(ACCOUNT);
        assertThat(back.startedAt()).isEqualTo(STARTED);
        assertThat(back.expiresAt()).isEqualTo(STARTED.plus(Session.DURATION));
        assertThat(back.revokedAt()).contains(STARTED.plusSeconds(60));
        assertThat(back.revocationReason()).contains(RevocationReason.PASSWORD_CHANGED);
    }

    // Sessão ativa: revogação nula na entidade e ausente de volta; entidade nova para inserção
    @Test
    void activeSessionRoundTrip() {
        Session session = Session.open(SessionId.newRandom(), ACCOUNT, STARTED);

        SessionJpaEntity entity = mapper.toEntity(session);
        Session back = mapper.toDomain(entity);

        assertThat(entity.isNew()).isTrue();
        assertThat(entity.getRevokedAt()).isNull();
        assertThat(entity.getRevocationReason()).isNull();
        assertThat(back.isActiveAt(STARTED)).isTrue();
    }

    // Refresh token: hash, sessão, emissão e uso preservados
    @Test
    void refreshTokenRoundTrip() {
        RefreshTokenEntry used = new RefreshTokenEntry(RefreshTokenHash.of("token-ficticio"), SessionId.newRandom(),
            STARTED, STARTED.plusSeconds(30));

        RefreshTokenJpaEntity entity = mapper.toEntity(used);

        assertThat(mapper.toDomain(entity)).isEqualTo(used);
        assertThat(entity.toString()).doesNotContain(used.hash().value());

        RefreshTokenEntry current = new RefreshTokenEntry(used.hash(), used.sessionId(), STARTED, null);
        assertThat(mapper.toDomain(mapper.toEntity(current)).isUsed()).isFalse();
    }
}
