package com.user.userapi.adapter.in.web.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.adapter.in.web.ChangePasswordRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * T17: {@code @ValidPassword} aplica as regras do R002-18 na nova senha da troca, com uma mensagem por regra violada,
 * sem nunca incluir a senha na mensagem. Validação real do Hibernate Validator sobre o DTO, sem Spring.
 */
class ValidPasswordValidatorTest {

    private static final String TOO_SHORT = "A senha deve ter pelo menos 12 caracteres.";
    private static final String TOO_LONG = "A senha deve ter no máximo 64 caracteres.";
    private static final String TOO_MANY_BYTES =
        "A senha deve ter no máximo 72 bytes em UTF-8 (caracteres acentuados e emojis ocupam mais de 1 byte).";
    private static final String CURRENT = "senha-atual-ficticia";
    private static final String EMOJI = "😀";

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeFactory() {
        factory.close();
    }

    private static List<String> newPasswordMessages(String newPassword) {
        Set<ConstraintViolation<ChangePasswordRequest>> violations =
            validator.validate(new ChangePasswordRequest(CURRENT, newPassword));
        return violations.stream()
            .filter(violation -> violation.getPropertyPath().toString().equals("newPassword"))
            .map(ConstraintViolation::getMessage)
            .toList();
    }

    // R002-18 CA-02: 12 e 64 caracteres ASCII são aceitos
    @ParameterizedTest
    @ValueSource(ints = {12, 30, 64})
    void acceptsLengthsWithinRules(int length) {
        assertThat(newPasswordMessages("a".repeat(length))).isEmpty();
    }

    // R002-18 CA-01: 11 caracteres -> só a regra de mínimo
    @Test
    void rejectsElevenCharacters() {
        assertThat(newPasswordMessages("a".repeat(11))).containsExactly(TOO_SHORT);
    }

    // R002-18 CA-01: 65 caracteres -> só a regra de máximo
    @Test
    void rejectsSixtyFiveCharacters() {
        assertThat(newPasswordMessages("a".repeat(65))).containsExactly(TOO_LONG);
    }

    // R002-18 CA-03: até 64 caracteres, mas mais de 72 bytes em UTF-8 -> regra de bytes
    @Test
    void rejectsMoreThanSeventyTwoBytes() {
        assertThat(newPasswordMessages("é".repeat(37))).containsExactly(TOO_MANY_BYTES);
        assertThat(newPasswordMessages(EMOJI.repeat(19))).containsExactly(TOO_MANY_BYTES);
    }

    // R002-18: 72 bytes exatos são aceitos; emoji conta como 1 caractere (code point)
    @Test
    void acceptsExactlySeventyTwoBytesAndCountsCodePoints() {
        assertThat(newPasswordMessages("é".repeat(36))).isEmpty();
        assertThat(newPasswordMessages(EMOJI.repeat(12))).isEmpty();
        assertThat(newPasswordMessages(EMOJI.repeat(11))).containsExactly(TOO_SHORT);
    }

    // Cada regra violada vira uma mensagem própria no campo
    @Test
    void reportsEveryViolatedRule() {
        assertThat(newPasswordMessages("é".repeat(65))).containsExactlyInAnyOrder(TOO_LONG, TOO_MANY_BYTES);
    }

    // Nulo: só o @NotNull informa (sem mensagem duplicada do @ValidPassword)
    @Test
    void nullIsReportedOnlyByNotNull() {
        assertThat(newPasswordMessages(null)).containsExactly("A nova senha é obrigatória.");
    }

    // A mensagem nunca contém a senha, nem quando ela tem cara de expressão de interpolação
    @ParameterizedTest
    @ValueSource(strings = {"curta", "${1+1}", "{jakarta}"})
    void messagesNeverContainThePassword(String newPassword) {
        List<String> messages = newPasswordMessages(newPassword);

        assertThat(messages).containsExactly(TOO_SHORT);
        assertThat(messages).allSatisfy(message -> assertThat(message).doesNotContain(newPassword));
    }

    // R002-06 CA-04: a senha atual não tem validação de formato (só precisa estar presente)
    @Test
    void currentPasswordHasNoFormatRule() {
        Set<ConstraintViolation<ChangePasswordRequest>> violations =
            validator.validate(new ChangePasswordRequest("x", "a".repeat(12)));

        assertThat(violations).isEmpty();
    }
}
