package com.user.userapi.application.account;

/**
 * Refresh token recusado, sem indicar o motivo: inexistente, já usado, de sessão revogada ou expirada, ou de conta
 * inativa (R002-10 a R002-13).
 */
public class InvalidRefreshTokenException extends RuntimeException {

    public InvalidRefreshTokenException() {
        super("Sessão inválida ou expirada.");
    }
}
