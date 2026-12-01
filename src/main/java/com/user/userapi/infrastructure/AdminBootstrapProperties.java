package com.user.userapi.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configurações em {@code app.security.admin} (R002-21).
 *
 * <p>Sem Bean Validation de propósito: a senha só é exigida enquanto não existir conta ADMIN, e quem a valida é o
 * caso de uso, com mensagem que cita a variável de ambiente e nunca o valor (a falha de validação de
 * {@code @ConfigurationProperties} pode imprimir o valor da propriedade). O {@code toString()} mascara a senha
 * (R002-24 CA-03).
 *
 * @param initialPassword senha inicial do primeiro ADMIN, vinda de {@code APP_SECURITY_ADMIN_INITIAL_PASSWORD}
 */
@ConfigurationProperties(prefix = "app.security.admin")
public record AdminBootstrapProperties(String initialPassword) {

    @Override
    public String toString() {
        return "AdminBootstrapProperties[initialPassword=***]";
    }
}
