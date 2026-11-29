package com.user.userapi.application.employee.port.in;

import com.user.userapi.application.employee.RegisterEmployeeCommand;
import com.user.userapi.domain.employee.Employee;

public interface RegisterEmployeeUseCase {

    Employee register(RegisterEmployeeCommand command);
}
