package com.user.userapi.domain.audit;

/** As cinco operações auditáveis de gestão de funcionários (seção 7.5; R004-01). */
public enum AuditAction {
    EMPLOYEE_CREATED,
    EMPLOYEE_UPDATED,
    EMPLOYEE_DELETED,
    EMPLOYEE_REACTIVATED,
    EMPLOYEE_PASSWORD_RESET
}
