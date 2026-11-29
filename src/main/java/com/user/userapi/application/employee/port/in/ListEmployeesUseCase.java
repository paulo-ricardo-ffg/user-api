package com.user.userapi.application.employee.port.in;

import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.domain.employee.Employee;

public interface ListEmployeesUseCase {

    PageResult<Employee> list(EmployeeSearchCriteria criteria, PageQuery page);
}
