package com.user.userapi.application.employee.port.in;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;

public interface ReactivateEmployeeUseCase {

    /** Reativa um excluído que o ator gerencia e gera nova senha temporária (R003-12). */
    EmployeeWithTemporaryPassword reactivate(AuthenticatedUser actor, String id);
}