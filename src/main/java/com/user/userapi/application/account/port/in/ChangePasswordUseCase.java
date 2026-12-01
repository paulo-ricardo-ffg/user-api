package com.user.userapi.application.account.port.in;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.ChangePasswordCommand;

public interface ChangePasswordUseCase {

    /**
     * Troca a própria senha e revoga todas as sessões da conta (R002-16).
     *
     * @throws com.user.userapi.application.account.SessionNoLongerValidException sessão deixou de ser válida
     * @throws com.user.userapi.application.account.CurrentPasswordMismatchException senha atual incorreta
     * @throws com.user.userapi.application.account.InvalidNewPasswordException nova senha fora das regras ou igual
     *         à atual
     */
    void changePassword(AuthenticatedUser user, ChangePasswordCommand command);
}
