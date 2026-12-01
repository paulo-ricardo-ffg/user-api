package com.user.userapi.adapter.out.persistence;

import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenJpaRepository extends JpaRepository<RefreshTokenJpaEntity, String> {

    /**
     * Atualização condicional da rotação (R002-13): devolve 1 só para a transação que marcou primeiro; uma
     * concorrente espera o lock de linha, reavalia {@code used_at is null} e afeta 0 linhas.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshTokenJpaEntity t set t.usedAt = :now where t.tokenHash = :hash and t.usedAt is null")
    int markUsed(@Param("hash") String hash, @Param("now") Instant now);
}
