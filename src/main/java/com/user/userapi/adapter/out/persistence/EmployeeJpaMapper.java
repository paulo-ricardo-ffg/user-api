package com.user.userapi.adapter.out.persistence;

import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import org.springframework.stereotype.Component;

/**
 * Converte entre o agregado do domínio e a entidade JPA. A reconstrução passa por
 * {@link Employee#restore}, então as invariantes do domínio são verificadas de novo na leitura.
 */
@Component
public class EmployeeJpaMapper {

    public EmployeeJpaEntity toEntity(Employee employee) {
        return new EmployeeJpaEntity(
            employee.id().value(),
            employee.name(),
            employee.email().value(),
            employee.department().name(),
            employee.role(),
            employee.status(),
            employee.createdAt(),
            employee.updatedAt(),
            employee.version());
    }

    public Employee toDomain(EmployeeJpaEntity entity) {
        return Employee.restore(
            EmployeeId.of(entity.getId()),
            entity.getName(),
            new Email(entity.getEmail()),
            new Department(entity.getDepartment()),
            entity.getRole(),
            entity.getStatus(),
            entity.getCreatedAt(),
            entity.getUpdatedAt(),
            entity.getVersion());
    }
}
