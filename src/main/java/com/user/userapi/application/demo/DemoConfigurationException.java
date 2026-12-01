package com.user.userapi.application.demo;

/**
 * Configuração do perfil {@code demo} inválida, ou carga impossível; impede a subida da aplicação, como a falha do
 * primeiro ADMIN. A mensagem cita a propriedade e a regra violada, nunca o valor de uma senha (R004-11 CA-02).
 */
public class DemoConfigurationException extends RuntimeException {

    public DemoConfigurationException(String message) {
        super(message);
    }

    public DemoConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
