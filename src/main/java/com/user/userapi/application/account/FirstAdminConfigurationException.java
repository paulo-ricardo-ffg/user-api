package com.user.userapi.application.account;

/**
 * Impede a criação do primeiro ADMIN e, com isso, a subida da aplicação (R002-21 CA-06). A mensagem cita a
 * variável de ambiente e a regra violada, nunca o valor.
 */
public class FirstAdminConfigurationException extends RuntimeException {

    public FirstAdminConfigurationException(String message) {
        super(message);
    }
}
