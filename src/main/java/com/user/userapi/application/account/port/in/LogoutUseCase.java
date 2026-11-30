package com.user.userapi.application.account.port.in;

import com.user.userapi.application.account.AuthenticatedUser;

public interface LogoutUseCase {

    /** Revoga só a sessão do usuário autenticado; idempotente (R002-15). */
    void logout(AuthenticatedUser user);
}
