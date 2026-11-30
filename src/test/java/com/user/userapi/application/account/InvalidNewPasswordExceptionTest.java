package com.user.userapi.application.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.domain.account.PasswordRuleViolation;
import java.util.List;
import org.junit.jupiter.api.Test;

class InvalidNewPasswordExceptionTest {

    // R002-18: uma mensagem fixa por regra violada, nunca com o valor da senha
    @Test
    void carriesOneFixedMessagePerViolation() {
        InvalidNewPasswordException violating = InvalidNewPasswordException.violating(
            List.of(PasswordRuleViolation.TOO_LONG, PasswordRuleViolation.TOO_MANY_BYTES));

        assertThat(violating.messages()).containsExactly(PasswordRuleViolation.TOO_LONG.message(),
            PasswordRuleViolation.TOO_MANY_BYTES.message());
        assertThat(InvalidNewPasswordException.sameAsCurrent().messages())
            .containsExactly(InvalidNewPasswordException.SAME_AS_CURRENT_MESSAGE);
        assertThatThrownBy(() -> InvalidNewPasswordException.violating(List.of()))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
