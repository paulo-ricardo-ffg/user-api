package com.user.userapi.domain.account;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Identificador da sessão, enviado no claim {@code sid} do access token.
 */
public record SessionId(UUID value) {

    /** Forma canônica do UUID (8-4-4-4-12 hexadecimais); o {@code UUID.fromString} aceitaria formas abreviadas. */
    private static final Pattern CANONICAL = Pattern.compile(
        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    public SessionId {
        if (value == null) {
            throw new InvalidAccountDataException("sessionId", "O id da sessão é obrigatório.");
        }
    }

    /** Novo id aleatório ({@code UUID.randomUUID()} usa {@code SecureRandom}). */
    public static SessionId newRandom() {
        return new SessionId(UUID.randomUUID());
    }

    /** Converte o texto do claim; qualquer coisa fora da forma canônica vira vazio, sem exceção. */
    public static Optional<SessionId> parse(String text) {
        if (text == null || !CANONICAL.matcher(text).matches()) {
            return Optional.empty();
        }
        return Optional.of(new SessionId(UUID.fromString(text)));
    }
}
