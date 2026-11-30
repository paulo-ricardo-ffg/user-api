package com.user.userapi.application.account;

import com.user.userapi.domain.account.PasswordRuleViolation;
import java.util.List;
import java.util.Objects;

/**
 * Nova senha recusada na troca: fora das regras do R002-18 ou igual à atual (R002-18 CA-04). As mensagens são fixas
 * e nunca incluem a senha.
 */
public class InvalidNewPasswordException extends RuntimeException {

    public static final String SAME_AS_CURRENT_MESSAGE = "A nova senha deve ser diferente da atual.";

    private final List<String> messages;

    private InvalidNewPasswordException(List<String> messages) {
        super(String.join(" ", messages));
        this.messages = List.copyOf(messages);
    }

    /** Nova senha que viola as regras de formação; a lista não pode ser vazia. */
    public static InvalidNewPasswordException violating(List<PasswordRuleViolation> violations) {
        Objects.requireNonNull(violations, "violations");
        if (violations.isEmpty()) {
            throw new IllegalArgumentException("Informe ao menos uma regra violada.");
        }
        return new InvalidNewPasswordException(violations.stream().map(PasswordRuleViolation::message).toList());
    }

    /** Nova senha igual à atual. */
    public static InvalidNewPasswordException sameAsCurrent() {
        return new InvalidNewPasswordException(List.of(SAME_AS_CURRENT_MESSAGE));
    }

    /** Mensagens para o campo {@code newPassword}, uma por regra violada. */
    public List<String> messages() {
        return messages;
    }
}
