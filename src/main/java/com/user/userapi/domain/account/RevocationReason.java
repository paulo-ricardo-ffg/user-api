package com.user.userapi.domain.account;

/**
 * Motivo da revogação de uma sessão. A spec 003 acrescenta {@code PASSWORD_RESET}.
 */
public enum RevocationReason {
    LOGOUT,
    PASSWORD_CHANGED,
    REFRESH_REUSE,
    ACCOUNT_LOCKED,
    EMPLOYEE_DEACTIVATED
}
