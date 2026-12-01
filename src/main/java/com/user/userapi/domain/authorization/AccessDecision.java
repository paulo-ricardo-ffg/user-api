package com.user.userapi.domain.authorization;

/**
 * Resultado da política de autorização. A application traduz: {@code NOT_VISIBLE} no mesmo 404 de um registro
 * inexistente e {@code FORBIDDEN} em 403 (R003-02 CA-04, R003-19).
 */
public enum AccessDecision {
    ALLOWED,
    NOT_VISIBLE,
    FORBIDDEN
}
