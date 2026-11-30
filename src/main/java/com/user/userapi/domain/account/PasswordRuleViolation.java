package com.user.userapi.domain.account;

/**
 * Regra de formação de senha violada (R002-18). Cada regra tem uma mensagem fixa em português, que nunca inclui
 * o valor da senha.
 */
public enum PasswordRuleViolation {

    TOO_SHORT("A senha deve ter pelo menos 12 caracteres."),
    TOO_LONG("A senha deve ter no máximo 64 caracteres."),
    TOO_MANY_BYTES("A senha deve ter no máximo 72 bytes em UTF-8 (caracteres acentuados e emojis ocupam mais de 1 byte).");

    private final String message;

    PasswordRuleViolation(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
