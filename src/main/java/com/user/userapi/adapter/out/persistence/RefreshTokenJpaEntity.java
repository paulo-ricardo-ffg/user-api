package com.user.userapi.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * Representação JPA da tabela {@code refresh_tokens}: guarda só o SHA-256 do token, nunca o valor. Só é inserida
 * pela entidade; a marcação de uso é uma atualização condicional no repositório (R002-13).
 */
@Entity
@Table(name = "refresh_tokens")
public class RefreshTokenJpaEntity implements Persistable<String> {

    @Id
    @Column(name = "token_hash", length = 64, nullable = false, updatable = false)
    private String tokenHash;

    @Column(name = "session_id", nullable = false, updatable = false)
    private UUID sessionId;

    @Column(name = "issued_at", nullable = false, updatable = false)
    private Instant issuedAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Transient
    private boolean isNew = true;

    /** Exigido pelo JPA. */
    protected RefreshTokenJpaEntity() {
    }

    RefreshTokenJpaEntity(String tokenHash, UUID sessionId, Instant issuedAt, Instant usedAt) {
        this.tokenHash = tokenHash;
        this.sessionId = sessionId;
        this.issuedAt = issuedAt;
        this.usedAt = usedAt;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public String getId() {
        return tokenHash;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    /** Sem o hash do token (R002-24). */
    @Override
    public String toString() {
        return "RefreshTokenJpaEntity[sessionId=" + sessionId + "]";
    }
}
