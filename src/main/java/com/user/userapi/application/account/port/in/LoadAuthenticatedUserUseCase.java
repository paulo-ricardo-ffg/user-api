package com.user.userapi.application.account.port.in;

import com.user.userapi.application.account.AuthenticatedUser;
import java.util.Optional;

public interface LoadAuthenticatedUserUseCase {

    /**
     * Relê no banco a sessão, a conta e o funcionário a partir dos claims {@code sub} e {@code sid} de um access
     * token já validado (R002-14). Vazio quando qualquer um deles deixou de ser válido.
     */
    Optional<AuthenticatedUser> load(String subject, String sessionId);
}
