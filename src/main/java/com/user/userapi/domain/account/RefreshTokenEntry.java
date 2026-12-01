package com.user.userapi.domain.account;

import java.time.Instant;

/**
 * Refresh token emitido para uma sessão (o atual ou um já trocado). {@code usedAt} é nulo enquanto não foi usado.
 * O {@code toString()} padrão é seguro porque o do {@link RefreshTokenHash} é mascarado.
 */
public record RefreshTokenEntry(RefreshTokenHash hash, SessionId sessionId, Instant issuedAt, Instant usedAt) {

    public RefreshTokenEntry {
        if (hash == null) {
            throw new InvalidAccountDataException("hash", "Campo obrigatório.");
        }
        if (sessionId == null) {
            throw new InvalidAccountDataException("sessionId", "Campo obrigatório.");
        }
        if (issuedAt == null) {
            throw new InvalidAccountDataException("issuedAt", "Campo obrigatório.");
        }
    }

    public boolean isUsed() {
        return usedAt != null;
    }
}
