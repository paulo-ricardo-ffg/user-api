package com.user.userapi.application.account.port.in;

import com.user.userapi.application.account.IssuedTokens;

public interface RefreshSessionUseCase {

    /**
     * Troca o refresh token por um novo par de tokens, dentro do prazo da sessão (R002-10 a R002-13).
     *
     * @throws com.user.userapi.application.account.InvalidRefreshTokenException token inexistente, usado, de sessão
     *         inativa ou de conta inativa
     * @throws com.user.userapi.application.account.PasswordChangeRequiredException troca de senha obrigatória
     */
    IssuedTokens refresh(String refreshToken);
}
