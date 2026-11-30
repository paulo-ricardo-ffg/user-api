package com.user.userapi.adapter.out.persistence;

import com.user.userapi.domain.account.AccountType;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountJpaRepository extends JpaRepository<AccountJpaEntity, String> {

    /** {@code SELECT ... FOR UPDATE} no PostgreSQL: serializa as tentativas na mesma conta (R002-20 CA-06). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AccountJpaEntity a where a.id = :id")
    Optional<AccountJpaEntity> findByIdForUpdate(@Param("id") String id);

    boolean existsByType(AccountType type);
}
