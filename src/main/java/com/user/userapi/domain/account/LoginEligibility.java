package com.user.userapi.domain.account;

/**
 * Resultado da verificação de elegibilidade para login. Só {@link #ELIGIBLE} leva à verificação real da senha.
 */
public enum LoginEligibility {
    LOCKED,
    INACTIVE,
    NO_USABLE_PASSWORD,
    ELIGIBLE
}
