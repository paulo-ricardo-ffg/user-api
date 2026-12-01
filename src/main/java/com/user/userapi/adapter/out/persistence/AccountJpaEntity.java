package com.user.userapi.adapter.out.persistence;

import com.user.userapi.domain.account.AccountType;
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
import org.springframework.data.domain.Persistable;

/**
 * Representação JPA da tabela {@code accounts}. Nunca sai do adaptador de persistência.
 *
 * <p>A funcional é atribuída pela aplicação e a tabela não tem {@code @Version}; por isso a entidade implementa
 * {@link Persistable}: com {@code isNew = true}, o Spring Data chama {@code persist} (insert, e a PK repetida vira
 * violação de {@code pk_accounts}) em vez de {@code merge}. O indicador é desligado depois do insert e ao carregar.
 */
@Entity
@Table(name = "accounts")
public class AccountJpaEntity implements Persistable<String> {

    @Id
    @Column(name = "id", length = 9, nullable = false, updatable = false)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", length = 20, nullable = false, updatable = false)
    private AccountType type;

    /** Igual à funcional para contas EMPLOYEE e nulo para ADMIN; sem relacionamento JPA. */
    @Column(name = "employee_id", length = 9, updatable = false)
    private String employeeId;

    @Column(name = "password_hash", length = 60)
    private String passwordHash;

    @Column(name = "password_change_required", nullable = false)
    private boolean passwordChangeRequired;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Transient
    private boolean isNew = true;

    /** Exigido pelo JPA. */
    protected AccountJpaEntity() {
    }

    AccountJpaEntity(String id, AccountType type, String employeeId, String passwordHash,
                     boolean passwordChangeRequired, int failedAttempts, Instant lockedUntil, Instant createdAt,
                     Instant updatedAt, boolean isNew) {
        this.id = id;
        this.type = type;
        this.employeeId = employeeId;
        this.passwordHash = passwordHash;
        this.passwordChangeRequired = passwordChangeRequired;
        this.failedAttempts = failedAttempts;
        this.lockedUntil = lockedUntil;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.isNew = isNew;
    }

    /**
     * Copia para esta entidade gerenciada o estado mutável de outra (vinda do mapeador). Usado pelo adaptador na
     * atualização, para que o Hibernate grave por "dirty checking" sem {@code merge}.
     */
    void copyMutableStateFrom(AccountJpaEntity source) {
        this.passwordHash = source.passwordHash;
        this.passwordChangeRequired = source.passwordChangeRequired;
        this.failedAttempts = source.failedAttempts;
        this.lockedUntil = source.lockedUntil;
        this.updatedAt = source.updatedAt;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    public AccountType getType() {
        return type;
    }

    public String getEmployeeId() {
        return employeeId;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public boolean isPasswordChangeRequired() {
        return passwordChangeRequired;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** Sem o hash da senha (R002-24 CA-03). */
    @Override
    public String toString() {
        return "AccountJpaEntity[id=" + id + ", type=" + type + "]";
    }
}
