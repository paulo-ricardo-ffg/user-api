package com.user.userapi.application.employee;

/**
 * O e-mail já é usado por outro funcionário (ativo ou inativo).
 */
public class EmailAlreadyInUseException extends RuntimeException {

    public EmailAlreadyInUseException() {
        super("E-mail já cadastrado.");
    }
}
