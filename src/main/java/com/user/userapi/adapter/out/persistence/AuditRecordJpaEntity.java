package com.user.userapi.adapter.out.persistence;

import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.audit.AuditAction;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Representação JPA de {@code audit_records}, com os campos citados em {@code audit_record_changes} na ordem do
 * registro de domínio ({@code position}). Só é inserida; nenhuma coluna é atualizável.
 */
@Entity
@Table(name = "audit_records")
public class AuditRecordJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "actor_id", length = 9, nullable = false, updatable = false)
    private String actorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_type", length = 20, nullable = false, updatable = false)
    private AccountType actorType;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", length = 40, nullable = false, updatable = false)
    private AuditAction action;

    @Column(name = "target_id", length = 9, nullable = false, updatable = false)
    private String targetId;

    @ElementCollection
    @CollectionTable(name = "audit_record_changes", joinColumns = @JoinColumn(name = "audit_record_id"))
    @OrderColumn(name = "position", nullable = false)
    private List<FieldChangeEmbeddable> changes = new ArrayList<>();

    /** Exigido pelo JPA. */
    protected AuditRecordJpaEntity() {
    }

    AuditRecordJpaEntity(Instant occurredAt, String actorId, AccountType actorType, AuditAction action,
                         String targetId, List<FieldChangeEmbeddable> changes) {
        this.occurredAt = occurredAt;
        this.actorId = actorId;
        this.actorType = actorType;
        this.action = action;
        this.targetId = targetId;
        this.changes = new ArrayList<>(changes);
    }

    public Long getId() {
        return id;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public String getActorId() {
        return actorId;
    }

    public AccountType getActorType() {
        return actorType;
    }

    public AuditAction getAction() {
        return action;
    }

    public String getTargetId() {
        return targetId;
    }

    public List<FieldChangeEmbeddable> getChanges() {
        return List.copyOf(changes);
    }
}
