package com.user.userapi.application.employee.port.in;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.RegisterEmployeeCommand;

public interface RegisterEmployeeUseCase {

    /** Cadastra o funcionário e a conta com senha temporária (R003-06, R003-07). */
    EmployeeWithTemporaryPassword register(AuthenticatedUser actor, RegisterEmployeeCommand command);
}