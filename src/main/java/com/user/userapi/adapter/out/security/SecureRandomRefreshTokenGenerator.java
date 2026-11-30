package com.user.userapi.adapter.out.security;

import com.user.userapi.application.account.port.out.RefreshTokenGenerator;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.stereotype.Component;

/**
 * Refresh token opaco (R002-09 CA-01): 32 bytes de {@link SecureRandom} em base64url sem preenchimento
 * (43 caracteres). Não carrega funcional, data nem cargo; o banco guarda só o SHA-256 dele.
 */
@Component
public class SecureRandomRefreshTokenGenerator implements RefreshTokenGenerator {

    static final int TOKEN_BYTES = 32;

    private final SecureRandom random = new SecureRandom();
    private final Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();

    @Override
    public String generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return encoder.encodeToString(bytes);
    }
}
