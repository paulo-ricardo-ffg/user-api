package com.user.userapi.domain.employee;

/**
 * Base type for violations of domain rules.
 */
public abstract class DomainException extends RuntimeException {

    protected DomainException(String message) {
        super(message);
    }
}
