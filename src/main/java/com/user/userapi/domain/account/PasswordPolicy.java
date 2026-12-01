package com.user.userapi.domain.account;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Regras de formação de senha (R002-18), num só lugar: usadas pelo validador web, pela troca de senha e pela
 * criação do primeiro ADMIN.
 * <p>
 * Caracteres são contados em <i>code points</i> (um emoji conta como 1). O limite de 72 bytes em UTF-8 existe
 * porque o BCrypt ignora o que passa disso.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 64;
    public static final int MAX_UTF8_BYTES = 72;

    private PasswordPolicy() {
    }

    /**
     * Devolve as regras violadas pela senha, na ordem do enum; lista vazia quando a senha é válida.
     * Nulo é tratado como curto demais.
     */
    public static List<PasswordRuleViolation> violationsOf(String raw) {
        if (raw == null) {
            return List.of(PasswordRuleViolation.TOO_SHORT);
        }
        List<PasswordRuleViolation> violations = new ArrayList<>(2);
        int length = raw.codePointCount(0, raw.length());
        if (length < MIN_LENGTH) {
            violations.add(PasswordRuleViolation.TOO_SHORT);
        }
        if (length > MAX_LENGTH) {
            violations.add(PasswordRuleViolation.TOO_LONG);
        }
        if (raw.getBytes(StandardCharsets.UTF_8).length > MAX_UTF8_BYTES) {
            violations.add(PasswordRuleViolation.TOO_MANY_BYTES);
        }
        return List.copyOf(violations);
    }

    /** Atalho para quem só precisa saber se a senha atende a todas as regras. */
    public static boolean isValid(String raw) {
        return violationsOf(raw).isEmpty();
    }
}
