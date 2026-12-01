package com.user.userapi.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmployeeJpaRepository
    extends JpaRepository<EmployeeJpaEntity, String>, JpaSpecificationExecutor<EmployeeJpaEntity> {

    boolean existsByEmail(String email);

    /**
     * Como na conta, o Hibernate gera {@code SELECT ... FOR NO KEY UPDATE} no PostgreSQL: conflita com o
     * {@code UPDATE} de um {@code PATCH} ou {@code DELETE} concorrente, que espera o commit (design 003, "Trava do
     * alvo na redefinição").
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from EmployeeJpaEntity e where e.id = :id")
    Optional<EmployeeJpaEntity> findByIdForUpdate(@Param("id") String id);
}
