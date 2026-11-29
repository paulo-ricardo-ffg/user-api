package com.user.userapi.application.employee;

/**
 * No free id was found within the allowed number of attempts.
 */
public class EmployeeIdGenerationException extends RuntimeException {

    public EmployeeIdGenerationException() {
        super("Não foi possível gerar uma funcional disponível.");
    }
}
