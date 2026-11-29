package com.user.userapi.application.employee.port.out;

import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import java.util.Optional;

public interface EmployeeRepository {

    boolean existsById(EmployeeId id);

    /** Considera funcionários em qualquer status, inclusive inativos. */
    boolean existsByEmail(Email email);

    Optional<Employee> findById(EmployeeId id);

    /**
     * Insere um novo funcionário.
     *
     * @throws com.user.userapi.application.employee.EmployeeIdAlreadyExistsException se o id já estiver em uso
     * @throws com.user.userapi.application.employee.EmailAlreadyInUseException se o e-mail já estiver em uso
     */
    Employee saveNew(Employee employee);

    /**
     * Atualiza um funcionário existente.
     *
     * @throws com.user.userapi.application.employee.EmployeeConcurrentUpdateException em colisão de versão
     */
    Employee update(Employee employee);

    PageResult<Employee> search(EmployeeSearchCriteria criteria, PageQuery page);
}
