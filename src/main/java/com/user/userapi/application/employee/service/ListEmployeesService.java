package com.user.userapi.application.employee.service;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.authorization.EmployeeAccessPolicy;
import com.user.userapi.domain.authorization.ListingScope;
import com.user.userapi.domain.employee.Employee;
import java.util.Objects;

/**
 * Listagem com alcance (R003-04): a política calcula o alcance do ator para a situação pedida (ativos pelo alcance de
 * consulta; inativos só para quem os gerencia) e o repositório o aplica na consulta, junto com os filtros.
 */
public class ListEmployeesService implements ListEmployeesUseCase {

    private final EmployeeRepository employeeRepository;

    public ListEmployeesService(EmployeeRepository employeeRepository) {
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
    }

    /**
     * Filtro, alcance, contagem e paginação acontecem no repositório (banco de dados). O record de critérios já
     * normaliza filtros em branco e usa ACTIVE como status padrão.
     */
    @Override
    public PageResult<Employee> list(AuthenticatedUser actor, EmployeeSearchCriteria criteria, PageQuery page) {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(criteria, "criteria");
        Objects.requireNonNull(page, "page");
        ListingScope scope = EmployeeAccessPolicy.listingScope(actor.actor(), criteria.status());
        return employeeRepository.search(criteria, scope, page);
    }
}
