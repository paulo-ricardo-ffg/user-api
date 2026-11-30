package com.user.userapi.adapter.in.web.validation;

import com.user.userapi.domain.account.PasswordPolicy;
import com.user.userapi.domain.account.PasswordRuleViolation;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.List;

/**
 * Delega para {@link PasswordPolicy#violationsOf}, para que as regras de senha existam num só lugar (o domínio).
 * Cada regra violada gera uma violação com a mensagem fixa da regra, que nunca inclui a senha.
 */
public class ValidPasswordValidator implements ConstraintValidator<ValidPassword, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        List<PasswordRuleViolation> violations = PasswordPolicy.violationsOf(value);
        if (violations.isEmpty()) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        for (PasswordRuleViolation violation : violations) {
            // As mensagens das regras são constantes sem "{" nem "$": não há interpolação de texto do cliente.
            context.buildConstraintViolationWithTemplate(violation.message()).addConstraintViolation();
        }
        return false;
    }
}
