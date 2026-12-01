package com.user.userapi.infrastructure;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Credencial técnica do Actuator, em {@code app.security.actuator} (spec 006, R006-05; Dúvida 4 = A).
 *
 * <p>Sem Bean Validation de propósito (mesmo motivo do {@link JwtProperties}): a falha de validação de
 * {@code @ConfigurationProperties} pode imprimir o valor no relatório de erro do Boot. As regras ficam em
 * {@link #credentials()}, com mensagens que citam só o nome da variável de ambiente, nunca o valor. O
 * {@code toString()} mascara a senha.
 *
 * @param username usuário técnico, vindo de {@code APP_SECURITY_ACTUATOR_USERNAME}
 * @param password senha técnica, vinda de {@code APP_SECURITY_ACTUATOR_PASSWORD}
 */
@ConfigurationProperties(prefix = "app.security.actuator")
public record ActuatorSecurityProperties(String username, String password) {

    static final String USERNAME_VARIABLE = "APP_SECURITY_ACTUATOR_USERNAME";
    static final String PASSWORD_VARIABLE = "APP_SECURITY_ACTUATOR_PASSWORD";

    static final int MIN_PASSWORD_LENGTH = 12;
    /** Limite do BCrypt: o Spring Security recusa senhas acima de 72 bytes. */
    static final int MAX_PASSWORD_BYTES = 72;

    static final String MISSING_PASSWORD_MESSAGE = PASSWORD_VARIABLE + " não está definida, mas " + USERNAME_VARIABLE
        + " está. Defina as duas ou nenhuma.";
    static final String MISSING_USERNAME_MESSAGE = USERNAME_VARIABLE + " não está definida, mas " + PASSWORD_VARIABLE
        + " está. Defina as duas ou nenhuma.";
    static final String SHORT_PASSWORD_MESSAGE = PASSWORD_VARIABLE + " deve ter no mínimo " + MIN_PASSWORD_LENGTH
        + " caracteres.";
    static final String LONG_PASSWORD_MESSAGE = PASSWORD_VARIABLE + " deve ter no máximo " + MAX_PASSWORD_BYTES
        + " bytes (limite do BCrypt).";
    static final String INVALID_USERNAME_MESSAGE = USERNAME_VARIABLE
        + " não pode conter ':' nem caracteres de controle.";

    /** Credencial técnica validada ({@code toString} mascarado). */
    public record Credentials(String username, String password) {

        @Override
        public String toString() {
            return "Credentials[username=" + username + ", password=***]";
        }
    }

    /**
     * A credencial técnica, se configurada.
     *
     * <ul>
     *   <li>Usuário e senha ausentes ou em branco: vazio (só o status do {@code health} fica público).</li>
     *   <li>Só um dos dois definido: falha citando a variável ausente.</li>
     *   <li>Senha com menos de 12 caracteres ou mais de 72 bytes em UTF-8: falha.</li>
     *   <li>Usuário com {@code ':'} (o HTTP Basic separa usuário e senha no primeiro {@code ':'}) ou caractere de
     *       controle: falha.</li>
     * </ul>
     *
     * @throws IllegalStateException se a configuração for inválida (mensagem sem valor algum)
     */
    public Optional<Credentials> credentials() {
        boolean hasUsername = isPresent(username);
        boolean hasPassword = isPresent(password);
        if (!hasUsername && !hasPassword) {
            return Optional.empty();
        }
        if (!hasPassword) {
            throw new IllegalStateException(MISSING_PASSWORD_MESSAGE);
        }
        if (!hasUsername) {
            throw new IllegalStateException(MISSING_USERNAME_MESSAGE);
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
        return Optional.of(new Credentials(username, password));
    }

    private static boolean isPresent(String value) {
        return value != null && !value.isBlank();
    }

    @Override
    public String toString() {
        return "ActuatorSecurityProperties[username=" + username + ", password=***]";
    }
}
