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

    /** Considers employees in every status, inactive included. */
    boolean existsByEmail(Email email);

    Optional<Employee> findById(EmployeeId id);

    /**
     * Inserts a new employee.
     *
     * @throws com.user.userapi.application.employee.EmployeeIdAlreadyExistsException if the id is taken
     * @throws com.user.userapi.application.employee.EmailAlreadyInUseException if the e-mail is taken
     */
    Employee saveNew(Employee employee);

    /**
     * Updates an existing employee.
     *
     * @throws com.user.userapi.application.employee.EmployeeConcurrentUpdateException on a version collision
     */
    Employee update(Employee employee);

    PageResult<Employee> search(EmployeeSearchCriteria criteria, PageQuery page);
}
