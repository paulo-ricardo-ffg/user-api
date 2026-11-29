package com.user.userapi.application.employee;

/**
 * The e-mail is already used by another employee (active or inactive).
 */
public class EmailAlreadyInUseException extends RuntimeException {

    public EmailAlreadyInUseException() {
        super("E-mail já cadastrado.");
    }
}
