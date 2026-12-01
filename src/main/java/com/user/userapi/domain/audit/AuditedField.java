package com.user.userapi.domain.audit;

/**
 * Campos que um registro de auditoria pode citar. {@link #PASSWORD} só indica a redefinição de senha e nunca leva
 * valor (R004-02 CA-05, R004-04).
 */
public enum AuditedField {
    NAME,
    EMAIL,
    DEPARTMENT,
    ROLE,
    STATUS,
    PASSWORD
}
