package com.user.userapi.adapter.out.security;

import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.domain.account.PasswordHash;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Hash de senha com BCrypt (R002-18 CA-05), custo {@value #STRENGTH}.
 *
 * <p>A verificação fictícia ({@link #verifyAgainstDummy(String)}) confere a entrada contra um hash calculado na
 * construção, com o mesmo custo, a partir de um valor aleatório que ninguém conhece; gasta o mesmo tempo de uma
 * verificação real e nunca dá certo (R002-06 CA-03).
 *
 * <p>O BCrypt só considera os primeiros 72 bytes. Senhas acima disso nunca chegam aqui pelos casos de uso (a
 * {@code PasswordPolicy} as recusa antes); por defesa, {@link #matches} devolve {@code false} para elas e a
 * verificação fictícia usa um texto fixo no lugar da entrada.
 */
@Component
public class BCryptPasswordHasher implements PasswordHasher {

    /** Custo do BCrypt (design 002, "Decisões internas"). Fica gravado em cada hash. */
    static final int STRENGTH = 10;

    /** Limite do algoritmo, em bytes UTF-8. */
    static final int MAX_BYTES = 72;

    /** Texto usado na verificação fictícia quando a entrada é nula ou passa do limite do BCrypt. */
    private static final String OVERSIZED_PLACEHOLDER = "entrada-fora-do-limite-do-bcrypt";

    private final BCryptPasswordEncoder encoder;
    private final String dummyHash;

    public BCryptPasswordHasher() {
        this.encoder = new BCryptPasswordEncoder(STRENGTH);
        this.dummyHash = encoder.encode(randomSecret());
    }

    @Override
    public PasswordHash hash(String raw) {
        if (raw == null || exceedsLimit(raw)) {
            throw new IllegalArgumentException("Senha ausente ou acima do limite do BCrypt.");
        }
        return new PasswordHash(encoder.encode(raw));
    }

    @Override
    public boolean matches(String raw, PasswordHash hash) {
        if (raw == null || hash == null || exceedsLimit(raw)) {
            verifyAgainstDummy(raw);
            return false;
        }
        return encoder.matches(raw, hash.value());
    }

    @Override
    public void verifyAgainstDummy(String raw) {
        dummyMatches(raw);
    }

    /** Verificação fictícia com resultado visível só para o teste: sempre {@code false} na prática. */
    boolean dummyMatches(String raw) {
        String input = raw == null || exceedsLimit(raw) ? OVERSIZED_PLACEHOLDER : raw;
        return encoder.matches(input, dummyHash);
    }

    private static boolean exceedsLimit(String raw) {
        return raw.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES;
    }

    /** 32 bytes aleatórios em base64 (44 caracteres, abaixo de 72 bytes); descartados depois do hash. */
    private static String randomSecret() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
