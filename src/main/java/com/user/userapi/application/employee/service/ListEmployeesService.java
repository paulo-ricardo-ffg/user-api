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
     * Filtro, contagem e paginação acontecem no repositório (banco de dados). O record de critérios já
     * normaliza filtros em branco e usa ACTIVE como status padrão.
     */
    @Override
    public PageResult<Employee> list(EmployeeSearchCriteria criteria, PageQuery page) {
        Objects.requireNonNull(criteria, "criteria");
        Objects.requireNonNull(page, "page");
        return employeeRepository.search(criteria, page);
    }
}
