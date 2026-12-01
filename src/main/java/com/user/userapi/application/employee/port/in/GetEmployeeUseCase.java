package com.user.userapi.application.employee.port.in;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.domain.employee.Employee;

public interface GetEmployeeUseCase {

    /** Consulta por funcional: só registros ativos e visíveis ao ator; o resto é o mesmo 404 (R003-05). */
    Employee get(AuthenticatedUser actor, String id);
}