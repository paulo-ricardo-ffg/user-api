package com.user.userapi.application.account;

/** Senha atual incorreta na troca de senha (R002-16 CA-04); a tentativa já foi contada para o bloqueio. */
public class CurrentPasswordMismatchException extends RuntimeException {

    public CurrentPasswordMismatchException() {
        super("Senha atual incorreta.");
    }
}
