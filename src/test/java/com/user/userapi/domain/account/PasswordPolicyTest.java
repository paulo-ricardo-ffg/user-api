package com.user.userapi.domain.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PasswordPolicyTest {

    /** Emoji fora do plano básico: 1 code point, 2 chars UTF-16 e 4 bytes em UTF-8. */
    private static final String EMOJI = "😀";

    // R002-18 CA-01: 11 e 65 code points são rejeitados
    @Test
    void rejectsElevenAndSixtyFiveCodePoints() {
        assertThat(PasswordPolicy.violationsOf("a".repeat(11))).containsExactly(PasswordRuleViolation.TOO_SHORT);
        assertThat(PasswordPolicy.violationsOf("a".repeat(65))).containsExactly(PasswordRuleViolation.TOO_LONG);
    }

    // R002-18 CA-02: 12 e 64 caracteres ASCII são aceitos (64 ASCII = 64 bytes, dentro dos 72)
    @Test
    void acceptsTwelveAndSixtyFourAscii() {
        assertThat(PasswordPolicy.violationsOf("a".repeat(12))).isEmpty();
        assertThat(PasswordPolicy.violationsOf("Senha-Ficticia#2026".repeat(3) + "abcdefg")).isEmpty();
        assertThat(PasswordPolicy.violationsOf("a".repeat(64))).isEmpty();
    }

    // R002-18 CA-03: até 64 caracteres, mas mais de 72 bytes em UTF-8 (acentos e emojis)
    @Test
    void rejectsMoreThanSeventyTwoBytesWithinSixtyFourChars() {
        String accented72Bytes = "á".repeat(36);
        String accented74Bytes = "á".repeat(37);
        String emoji76Bytes = EMOJI.repeat(19);

        assertThat(accented72Bytes.getBytes(StandardCharsets.UTF_8)).hasSize(72);
        assertThat(PasswordPolicy.violationsOf(accented72Bytes)).isEmpty();
        assertThat(PasswordPolicy.violationsOf(accented74Bytes)).containsExactly(PasswordRuleViolation.TOO_MANY_BYTES);
        assertThat(PasswordPolicy.violationsOf(emoji76Bytes)).containsExactly(PasswordRuleViolation.TOO_MANY_BYTES);
        // 60 ASCII + 3 emojis = 63 caracteres e 72 bytes (limite); com 4 emojis = 64 caracteres e 76 bytes
        assertThat(PasswordPolicy.violationsOf("a".repeat(60) + EMOJI.repeat(3))).isEmpty();
        assertThat(PasswordPolicy.violationsOf("a".repeat(60) + EMOJI.repeat(4)))
            .containsExactly(PasswordRuleViolation.TOO_MANY_BYTES);
    }

    // Design: caractere é contado em code points, então um emoji conta como 1
    @Test
    void countsEmojiAsOneCharacter() {
        String twelveEmojis = EMOJI.repeat(12);
        String elevenEmojis = EMOJI.repeat(11);

        assertThat(twelveEmojis).hasSize(24);
        assertThat(PasswordPolicy.violationsOf(twelveEmojis)).isEmpty();
        assertThat(PasswordPolicy.violationsOf(elevenEmojis)).containsExactly(PasswordRuleViolation.TOO_SHORT);
    }

    // Design: nulo é tratado como curto demais
    @Test
    void nullIsTooShort() {
        assertThat(PasswordPolicy.violationsOf(null)).containsExactly(PasswordRuleViolation.TOO_SHORT);
        assertThat(PasswordPolicy.violationsOf("")).containsExactly(PasswordRuleViolation.TOO_SHORT);
    }

    // Design: mais de uma regra pode ser violada ao mesmo tempo
    @Test
    void reportsEveryViolatedRule() {
        assertThat(PasswordPolicy.violationsOf("á".repeat(65)))
            .containsExactly(PasswordRuleViolation.TOO_LONG, PasswordRuleViolation.TOO_MANY_BYTES);
    }

    // Design e R002-21 CA-06: mensagens fixas em português, sem o valor da senha
    @Test
    void violationsHaveFixedPortugueseMessages() {
        assertThat(PasswordRuleViolation.TOO_SHORT.message())
            .isEqualTo("A senha deve ter pelo menos 12 caracteres.");
        assertThat(PasswordRuleViolation.TOO_LONG.message())
            .isEqualTo("A senha deve ter no máximo 64 caracteres.");
        assertThat(PasswordRuleViolation.TOO_MANY_BYTES.message())
            .isEqualTo("A senha deve ter no máximo 72 bytes em UTF-8 (caracteres acentuados e emojis ocupam mais de 1 byte).");
    }

    // Atalho isValid: verdadeiro só sem nenhuma violação
    @Test
    void isValidOnlyWithoutViolations() {
        assertThat(PasswordPolicy.isValid("a".repeat(12))).isTrue();
        assertThat(PasswordPolicy.isValid("a".repeat(11))).isFalse();
        assertThat(PasswordPolicy.isValid(null)).isFalse();
    }

    // Design: a lista devolvida não pode ser alterada por quem chama
    @Test
    void returnedListIsUnmodifiable() {
        var violations = PasswordPolicy.violationsOf("curta");
        assertThatThrownBy(() -> violations.add(PasswordRuleViolation.TOO_LONG))
            .isInstanceOf(UnsupportedOperationException.class);
    }
}
