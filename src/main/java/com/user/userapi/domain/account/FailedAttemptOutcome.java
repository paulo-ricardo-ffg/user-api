package com.user.userapi.domain.account;

/**
 * Efeito de uma tentativa de senha errada: apenas contada ou, na 5ª falha, bloqueio da conta.
 */
public enum FailedAttemptOutcome {
    COUNTED,
    LOCKED
}
