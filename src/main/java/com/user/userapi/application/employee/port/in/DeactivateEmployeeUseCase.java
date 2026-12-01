package com.user.userapi.application.employee.port.in;

import com.user.userapi.application.account.AuthenticatedUser;

public interface DeactivateEmployeeUseCase {

    /** Exclusão lógica, se o ator gerencia o alvo (R003-11). */
    void deactivate(AuthenticatedUser actor, String id);
}