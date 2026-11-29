package com.user.userapi.application.employee.service;

import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.employee.Employee;
import java.util.Objects;

public class ListEmployeesService implements ListEmployeesUseCase {

    private final EmployeeRepository employeeRepository;

    public ListEmployeesService(EmployeeRepository employeeRepository) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
    }

    /**
     * Filtering, counting and paging happen in the repository (database). The criteria record already
     * normalizes blank filters and defaults the status to ACTIVE.
     */
    @Override
    public PageResult<Employee> list(EmployeeSearchCriteria criteria, PageQuery page) {
        Objects.requireNonNull(criteria, "criteria");
        Objects.requireNonNull(page, "page");
        return employeeRepository.search(criteria, page);
    }
}
