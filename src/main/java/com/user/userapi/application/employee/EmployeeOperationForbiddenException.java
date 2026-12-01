package com.user.userapi.application.employee;

/**
 * A política de autorização negou a operação sobre um alvo visível, ou a criação (R003-06, R003-09 a R003-13).
 * Vira 403, com texto distinto do 403 de troca obrigatória de senha (R003-19 CA-01). Não carrega dado do alvo.
 */
public class EmployeeOperationForbiddenException extends RuntimeException {

    public EmployeeOperationForbiddenException() {
        super("Você não tem permissão para esta operação.");
    }
}
