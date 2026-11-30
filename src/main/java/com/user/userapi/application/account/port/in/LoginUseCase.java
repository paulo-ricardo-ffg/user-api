package com.user.userapi.application.account.port.in;

import com.user.userapi.application.account.IssuedTokens;
import com.user.userapi.application.account.LoginCommand;

public interface LoginUseCase {

    /**
     * Autentica pela funcional e senha e abre uma sessão (R002-05).
     *
     * @throws com.user.userapi.application.account.InvalidCredentialsException em qualquer falha, sempre igual
     */
    IssuedTokens login(LoginCommand command);
}
