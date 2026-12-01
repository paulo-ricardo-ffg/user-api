package com.user.userapi.application.employee.port.in;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.employee.UpdateEmployeeCommand;
import com.user.userapi.domain.employee.Employee;

public interface UpdateEmployeeUseCase {

    /** Alteração parcial, tudo ou nada, conforme as permissões por campo (R003-08 a R003-10). */
    Employee update(AuthenticatedUser actor, String id, UpdateEmployeeCommand command);
}