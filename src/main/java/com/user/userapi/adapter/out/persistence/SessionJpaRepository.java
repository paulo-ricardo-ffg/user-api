package com.user.userapi.adapter.out.persistence;

import com.user.userapi.domain.account.RevocationReason;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Revogações são atualizações condicionais ({@code revoked_at is null}); o retorno é o número de linhas afetadas.
 * O contexto de persistência é sincronizado antes e limpo depois, para não deixar entidades desatualizadas.
 */
public interface SessionJpaRepository extends JpaRepository<SessionJpaEntity, UUID> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update SessionJpaEntity s set s.revokedAt = :now, s.revocationReason = :reason "
        + "where s.id = :id and s.revokedAt is null")
    int revokeIfActive(@Param("id") UUID id, @Param("reason") RevocationReason reason, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update SessionJpaEntity s set s.revokedAt = :now, s.revocationReason = :reason "
        + "where s.accountId = :accountId and s.revokedAt is null")
    int revokeAllActiveByAccount(@Param("accountId") String accountId, @Param("reason") RevocationReason reason,
                                 @Param("now") Instant now);
}
