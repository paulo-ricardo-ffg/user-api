package com.user.userapi.adapter.out.persistence;

import com.user.userapi.domain.account.RevocationReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * Representação JPA da tabela {@code sessions}. Só é inserida pela entidade; a revogação é feita por atualização
 * condicional no repositório. Id atribuído pela aplicação, por isso {@link Persistable} (ver {@link AccountJpaEntity}).
 */
@Entity
@Table(name = "sessions")
public class SessionJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "account_id", length = 9, nullable = false, updatable = false)
    private String accountId;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "revocation_reason", length = 30)
    private RevocationReason revocationReason;

    @Transient
    private boolean isNew = true;

    /** Exigido pelo JPA. */
    protected SessionJpaEntity() {
    }

    SessionJpaEntity(UUID id, String accountId, Instant startedAt, Instant expiresAt, Instant revokedAt,
                     RevocationReason revocationReason) {
        this.id = id;
        this.accountId = accountId;
        this.startedAt = startedAt;
        this.expiresAt = expiresAt;
        this.revokedAt = revokedAt;
        this.revocationReason = revocationReason;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    public String getAccountId() {
        return accountId;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public RevocationReason getRevocationReason() {
        return revocationReason;
    }
}
