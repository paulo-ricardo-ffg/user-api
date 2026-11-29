package com.user.userapi.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Allowed department (table {@code departments}, filled by the Flyway migration). Read only.
 */
@Entity
@Table(name = "departments")
public class DepartmentJpaEntity {

    @Id
    @Column(name = "name", length = 50, nullable = false, updatable = false)
    private String name;

    /** Required by JPA. */
    protected DepartmentJpaEntity() {
    }

    public String getName() {
        return name;
    }
}
