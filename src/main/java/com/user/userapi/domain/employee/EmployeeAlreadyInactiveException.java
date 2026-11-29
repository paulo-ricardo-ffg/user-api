package com.user.userapi.domain.employee;

/**
 * Um funcionário inativo não pode ser desativado de novo.
 */
public class EmployeeAlreadyInactiveException extends DomainException {

    public EmployeeAlreadyInactiveException() {
        super("Funcionário já está inativo.");
    }
}
