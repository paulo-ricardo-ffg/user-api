package com.user.userapi.application.employee;

/**
 * O funcionário não existe, está inativo ou o id tem formato inválido (a mesma resposta em todos os casos).
 */
public class EmployeeNotFoundException extends RuntimeException {

    public EmployeeNotFoundException() {
        super("Funcionário não encontrado.");
    }
}
