package com.user.userapi.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface EmployeeJpaRepository
    extends JpaRepository<EmployeeJpaEntity, String>, JpaSpecificationExecutor<EmployeeJpaEntity> {

    boolean existsByEmail(String email);
}
