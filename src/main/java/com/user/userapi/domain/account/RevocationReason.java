package com.user.userapi.domain.account;

/**
 * Motivo da revogação de uma sessão. {@code PASSWORD_RESET} vem da spec 003 (R003-13) e exige a migration V4.
 */
public enum RevocationReason {
    LOGOUT,
    PASSWORD_CHANGED,
    REFRESH_REUSE,
    ACCOUNT_LOCKED,
    EMPLOYEE_DEACTIVATED,
    PASSWORD_RESET
}
