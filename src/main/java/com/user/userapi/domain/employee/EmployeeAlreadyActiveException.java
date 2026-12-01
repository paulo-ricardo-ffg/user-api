package com.user.userapi.domain.employee;

/**
 * Um funcionário ativo não pode ser reativado (R003-12 CA-03).
 */
public class EmployeeAlreadyActiveException extends DomainException {

    public EmployeeAlreadyActiveException() {
        super("O funcionário já está ativo.");
    }
}
