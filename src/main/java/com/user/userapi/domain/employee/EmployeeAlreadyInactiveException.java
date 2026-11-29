package com.user.userapi.domain.employee;

/**
 * An inactive employee cannot be deactivated again.
 */
public class EmployeeAlreadyInactiveException extends DomainException {

    public EmployeeAlreadyInactiveException() {
        super("Funcionário já está inativo.");
    }
}
