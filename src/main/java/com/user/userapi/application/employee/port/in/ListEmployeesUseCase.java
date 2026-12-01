package com.user.userapi.application.employee.port.in;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.domain.employee.Employee;

public interface ListEmployeesUseCase {

    /** Lista só o alcance do ator, aplicado na consulta ao banco (R003-04). */
    PageResult<Employee> list(AuthenticatedUser actor, EmployeeSearchCriteria criteria, PageQuery page);
}