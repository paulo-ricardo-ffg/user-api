package com.user.userapi.domain.employee;

/**
 * Tipo base para violações de regras do domínio.
 */
public abstract class DomainException extends RuntimeException {

    protected DomainException(String message) {
        super(message);
    }
}
