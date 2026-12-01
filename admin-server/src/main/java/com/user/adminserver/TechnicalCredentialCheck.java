package com.user.adminserver;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Exige, na subida, a credencial técnica da API no {@code instance-auth} do SBA (spec 006, R006-08; design:
 * "Credencial técnica ausente").
 *
 * <p>O {@code application.yaml} lê {@code ${APP_SECURITY_ACTUATOR_USERNAME}} e {@code ${APP_SECURITY_ACTUATOR_PASSWORD}}
 * sem valor padrão, mas o {@code Binder} do Boot <b>ignora</b> marcadores não resolvidos ao preencher
 * {@code AdminServerProperties} (o texto {@code ${...}} viraria o usuário e a senha enviados à API). Por isso as
 * duas chaves são lidas aqui com {@link Environment#getRequiredProperty(String)}, que resolve o marcador e falha com
 * "Could not resolve placeholder '&lt;VARIÁVEL&gt;'": a mensagem cita só o nome da variável, nunca um valor. Valor
 * vazio não é barrado (o Compose já recusa com {@code :?}; a API responde 401 e o painel só mostra o {@code status}).
 */
@Configuration(proxyBeanMethods = false)
class TechnicalCredentialCheck {

    static final String USERNAME_KEY = "spring.boot.admin.instance-auth.service-map.user-api.user-name";
    static final String PASSWORD_KEY = "spring.boot.admin.instance-auth.service-map.user-api.user-password";

    TechnicalCredentialCheck(Environment environment) {
        environment.getRequiredProperty(USERNAME_KEY);
        environment.getRequiredProperty(PASSWORD_KEY);
    }
}
