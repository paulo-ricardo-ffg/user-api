package com.user.userapi.domain.account;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * SHA-256 do refresh token, em 64 caracteres hexadecimais minúsculos. Só o hash é gravado (R002-09 CA-02).
 * Sem sal: o token tem 256 bits aleatórios, e o hash precisa ser buscável.
 * O {@code toString()} é mascarado para o hash não ir para log (R002-24).
 */
public record RefreshTokenHash(String value) {

    private static final Pattern FORMAT = Pattern.compile("[0-9a-f]{64}");

    public RefreshTokenHash {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new InvalidAccountDataException("refreshTokenHash",
                "O hash do refresh token deve ter 64 caracteres hexadecimais minúsculos.");
        }
    }

    /** Calcula o SHA-256 do token recebido (texto em UTF-8). */
    public static RefreshTokenHash of(String rawToken) {
        if (rawToken == null) {
            throw new InvalidAccountDataException("refreshToken", "O refresh token é obrigatório.");
        }
        byte[] digest = sha256().digest(rawToken.getBytes(StandardCharsets.UTF_8));
        return new RefreshTokenHash(HexFormat.of().formatHex(digest));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            // Toda JDK é obrigada a oferecer SHA-256; chegar aqui é erro de ambiente.
            throw new IllegalStateException("SHA-256 indisponível na JDK.", e);
        }
    }

    @Override
    public String toString() {
        return "RefreshTokenHash[***]";
    }
}
