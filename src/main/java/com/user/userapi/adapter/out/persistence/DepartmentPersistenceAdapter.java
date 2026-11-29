package com.user.userapi.adapter.out.persistence;

import com.user.userapi.application.employee.port.out.DepartmentRepository;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Pertencimento à lista de departamentos: busca exata pela chave primária, sem normalização.
 */
@Component
public class DepartmentPersistenceAdapter implements DepartmentRepository {

    private final DepartmentJpaRepository repository;

    public DepartmentPersistenceAdapter(DepartmentJpaRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    @Override
    public boolean existsByName(String name) {
        return repository.existsById(name);
    }
}
