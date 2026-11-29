package com.user.userapi.application.employee;

/**
 * Nenhum id livre foi encontrado dentro do número de tentativas permitido.
 */
public class EmployeeIdGenerationException extends RuntimeException {

    public EmployeeIdGenerationException() {
        super("Não foi possível gerar uma funcional disponível.");
    }
}
