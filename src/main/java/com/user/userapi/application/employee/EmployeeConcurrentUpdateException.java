package com.user.userapi.application.employee;

/**
 * O funcionário foi alterado por outra operação entre a leitura e a gravação (concorrência otimista).
 */
public class EmployeeConcurrentUpdateException extends RuntimeException {

    public EmployeeConcurrentUpdateException() {
        super("O funcionário foi alterado por outra operação. Tente novamente.");
    }
}
