package com.user.userapi.application.employee.port.in;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;

public interface ResetEmployeePasswordUseCase {

    /** Gera nova senha temporária para outra pessoa e revoga as sessões dela (R003-13). */
    EmployeeWithTemporaryPassword resetPassword(AuthenticatedUser actor, String id);
}