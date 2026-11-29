package com.user.userapi.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Departamento permitido (tabela {@code departments}, preenchida pela migration do Flyway). Somente leitura.
 */
@Entity
@Table(name = "departments")
public class DepartmentJpaEntity {

    @Id
    @Column(name = "name", length = 50, nullable = false, updatable = false)
    private String name;

    /** Exigido pelo JPA. */
    protected DepartmentJpaEntity() {
    }

    public String getName() {
        return name;
    }
}
