package com.user.userapi.application.employee;

/**
 * The employee does not exist, is inactive or the id has an invalid format (same answer for all cases).
 */
public class EmployeeNotFoundException extends RuntimeException {

    public EmployeeNotFoundException() {
        super("Funcionário não encontrado.");
    }
}
