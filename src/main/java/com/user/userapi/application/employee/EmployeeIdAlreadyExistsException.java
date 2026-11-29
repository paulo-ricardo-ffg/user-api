package com.user.userapi.application.employee;

/**
 * Lançada pelo repositório quando, na gravação, o id gerado coincide com um já existente.
 * Tratada pelo laço de novas tentativas do cadastro.
 */
public class EmployeeIdAlreadyExistsException extends RuntimeException {

    public EmployeeIdAlreadyExistsException() {
        super("A funcional gerada já existe.");
    }
}
