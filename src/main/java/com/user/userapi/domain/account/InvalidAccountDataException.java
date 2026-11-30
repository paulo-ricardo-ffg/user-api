package com.user.userapi.domain.account;

import com.user.userapi.domain.employee.DomainException;

/**
 * Um atributo da conta ou da sessão viola uma invariante (erro de programação ou dado corrompido).
 * Leva o nome do campo com problema; a mensagem nunca inclui senha, hash ou token.
 */
public class InvalidAccountDataException extends DomainException {

    private final String field;

    public InvalidAccountDataException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String field() {
        return field;
    }
}
