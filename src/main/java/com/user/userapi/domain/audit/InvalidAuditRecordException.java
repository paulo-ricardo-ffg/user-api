package com.user.userapi.domain.audit;

import com.user.userapi.domain.employee.DomainException;

/**
 * Um registro de auditoria viola uma invariante (erro de programação, nunca entrada do usuário). Leva o nome do
 * atributo com problema; a mensagem nunca inclui valores auditados, senha, hash ou token.
 */
public class InvalidAuditRecordException extends DomainException {

    private final String field;

    public InvalidAuditRecordException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String field() {
        return field;
    }
}
