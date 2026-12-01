package com.user.userapi.application.employee;

/**
 * Inconsistência: o funcionário não tem conta de acesso (registros de sandbox anteriores à spec 002). A reativação e
 * a redefinição de senha falham sem gravar nada; a API responde o 500 genérico (Dúvida 8 da spec 003).
 * A mensagem é fixa e não carrega dado do funcionário.
 */
public class EmployeeAccountMissingException extends RuntimeException {

    public EmployeeAccountMissingException() {
        super("Funcionário sem conta de acesso.");
    }
}
