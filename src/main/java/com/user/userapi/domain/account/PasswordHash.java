package com.user.userapi.domain.account;

/**
 * Hash de senha já calculado pela porta de saída. O domínio não sabe calcular nem conferir o hash.
 * O {@code toString()} é mascarado para o hash nunca ir para log (R002-24 CA-03).
 */
public record PasswordHash(String value) {

    public PasswordHash {
        if (value == null || value.isBlank()) {
            throw new InvalidAccountDataException("passwordHash", "O hash da senha é obrigatório.");
        }
    }

    @Override
    public String toString() {
        return "PasswordHash[***]";
    }
}
