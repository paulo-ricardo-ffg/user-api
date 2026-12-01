package com.user.userapi.application.account;

/**
 * Falha do login, sempre a mesma, sem indicar o motivo (R002-06): funcional inexistente ou com formato inválido,
 * conta inativa, bloqueada ou sem senha utilizável, senha errada ou fora das regras.
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Funcional ou senha inválidos.");
    }
}
