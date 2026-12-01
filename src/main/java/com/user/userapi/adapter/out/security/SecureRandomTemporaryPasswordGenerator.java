package com.user.userapi.adapter.out.security;

import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.application.account.port.out.TemporaryPasswordGenerator;
import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/**
 * Senha temporária (R003-07 CA-02): 20 caracteres de {@code [A-Za-z0-9]} sorteados com {@link SecureRandom}
 * ({@code nextInt(62)}, distribuição uniforme), cerca de 119 bits. Sem símbolos, para facilitar o uso em {@code curl}
 * no Windows; cumpre o R002-18 (12 a 64 caracteres, 20 bytes). O valor nunca é registrado em log.
 */
@Component
public class SecureRandomTemporaryPasswordGenerator implements TemporaryPasswordGenerator {

    static final int LENGTH = 20;
    static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

    private final SecureRandom random = new SecureRandom();

    @Override
    public TemporaryPassword generate() {
        char[] chars = new char[LENGTH];
        for (int i = 0; i < LENGTH; i++) {
            chars[i] = ALPHABET.charAt(random.nextInt(ALPHABET.length()));
        }
        return new TemporaryPassword(new String(chars));
    }
}
