package com.user.userapi.adapter.out.persistence;

import com.user.userapi.domain.account.AccountType;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountJpaRepository extends JpaRepository<AccountJpaEntity, String> {

    /**
     * O Hibernate gera {@code SELECT ... FOR NO KEY UPDATE} no PostgreSQL (confirmado na T14): serializa as tentativas
     * na mesma conta (R002-20 CA-06) sem bloquear a conferência da FK ao gravar sessões da conta.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AccountJpaEntity a where a.id = :id")
    Optional<AccountJpaEntity> findByIdForUpdate(@Param("id") String id);

    boolean existsByType(AccountType type);
}
