package com.user.userapi.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configurações em {@code app.security.jwt} (R002-07, R002-08).
 *
 * <p>Sem Bean Validation de propósito: a falha de validação de {@code @ConfigurationProperties} pode imprimir o valor
 * da propriedade no relatório de erro do Boot. A chave é validada só pelo {@link RsaPrivateKeyLoader}, com mensagem
 * que nunca traz o valor. O {@code toString()} mascara a chave (R002-24 CA-03).
 *
 * @param privateKey chave privada RSA (PKCS#8, base64), vinda de {@code APP_SECURITY_JWT_PRIVATE_KEY}
 * @param issuer     emissor ({@code iss}) dos access tokens
 */
@ConfigurationProperties(prefix = "app.security.jwt")
public record JwtProperties(String privateKey, String issuer) {

    @Override
    public String toString() {
        return "JwtProperties[privateKey=***, issuer=" + issuer + "]";
    }
}
