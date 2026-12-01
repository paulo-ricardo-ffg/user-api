package com.user.adminserver;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Credencial de login do painel, em {@code admin.security} (spec 006, R006-07 CA-05; Dúvida D3 = A).
 *
 * <p>Sem Bean Validation de propósito (mesmo motivo do {@code ActuatorSecurityProperties} da API): a falha de
 * validação de {@code @ConfigurationProperties} pode imprimir o valor no relatório de erro do Boot. As regras ficam
 * em {@link #credentials()}, com mensagens que citam só o nome da variável de ambiente, nunca o valor. O
 * {@code toString()} mascara a senha.
 *
 * @param username usuário do painel, vindo de {@code ADMIN_SERVER_USERNAME}
 * @param password senha do painel, vinda de {@code ADMIN_SERVER_PASSWORD}
 */
@ConfigurationProperties(prefix = "admin.security")
public record AdminSecurityProperties(String username, String password) {

    static final String USERNAME_VARIABLE = "ADMIN_SERVER_USERNAME";
    static final String PASSWORD_VARIABLE = "ADMIN_SERVER_PASSWORD";

    static final int MIN_PASSWORD_LENGTH = 12;
    /** Limite do BCrypt: o Spring Security recusa senhas acima de 72 bytes. */
    static final int MAX_PASSWORD_BYTES = 72;

    static final String MISSING_BOTH_MESSAGE = USERNAME_VARIABLE + " e " + PASSWORD_VARIABLE
        + " não estão definidas. Defina as duas para o login do painel.";
    static final String MISSING_USERNAME_MESSAGE = USERNAME_VARIABLE
        + " não está definida. Defina as duas para o login do painel.";
    static final String MISSING_PASSWORD_MESSAGE = PASSWORD_VARIABLE
        + " não está definida. Defina as duas para o login do painel.";
    static final String SHORT_PASSWORD_MESSAGE = PASSWORD_VARIABLE + " deve ter no mínimo " + MIN_PASSWORD_LENGTH
        + " caracteres.";
    static final String LONG_PASSWORD_MESSAGE = PASSWORD_VARIABLE + " deve ter no máximo " + MAX_PASSWORD_BYTES
        + " bytes (limite do BCrypt).";
    static final String INVALID_USERNAME_MESSAGE = USERNAME_VARIABLE
        + " não pode conter ':' nem caracteres de controle.";

    /** Credencial do painel validada ({@code toString} mascarado). */
    public record Credentials(String username, String password) {

        @Override
        public String toString() {
            return "Credentials[username=" + username + ", password=***]";
        }
    }

    /**
     * A credencial do painel, validada.
     *
     * <ul>
     *   <li>Usuário ou senha ausente ou em branco: falha citando a(s) variável(is) ausente(s).</li>
     *   <li>Usuário com {@code ':'} ou caractere de controle: falha.</li>
     *   <li>Senha com menos de 12 caracteres ou mais de 72 bytes em UTF-8: falha.</li>
     * </ul>
     *
     * @throws IllegalStateException se a configuração for inválida (mensagem sem valor algum)
     */
    public Credentials credentials() {
        boolean hasUsername = isPresent(username);
        boolean hasPassword = isPresent(password);
        if (!hasUsername && !hasPassword) {
            throw new IllegalStateException(MISSING_BOTH_MESSAGE);
        }
        if (!hasUsername) {
            throw new IllegalStateException(MISSING_USERNAME_MESSAGE);
        }
        if (!hasPassword) {
            throw new IllegalStateException(MISSING_PASSWORD_MESSAGE);
        }
        if (username.codePoints().anyMatch(c -> c == ':' || Character.isISOControl(c))) {
            throw new IllegalStateException(INVALID_USERNAME_MESSAGE);
        }
        if (password.codePointCount(0, password.length()) < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(SHORT_PASSWORD_MESSAGE);
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new IllegalStateException(LONG_PASSWORD_MESSAGE);
        }
        return new Credentials(username, password);
    }

    private static boolean isPresent(String value) {
        return value != null && !value.isBlank();
    }

    @Override
    public String toString() {
        return "AdminSecurityProperties[username=" + username + ", password=***]";
    }
}
