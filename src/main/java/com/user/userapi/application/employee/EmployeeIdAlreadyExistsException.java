package com.user.userapi.application.employee;

/**
 * Raised by the repository when the generated id collides with an existing one on save.
 * Handled by the registration retry loop.
 */
public class EmployeeIdAlreadyExistsException extends RuntimeException {

    public EmployeeIdAlreadyExistsException() {
        super("A funcional gerada já existe.");
    }
}
