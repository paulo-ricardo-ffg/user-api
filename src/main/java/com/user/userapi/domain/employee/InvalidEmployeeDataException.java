package com.user.userapi.domain.employee;

/**
 * Um atributo do funcionário viola uma invariante. Leva o nome do campo com problema.
 */
public class InvalidEmployeeDataException extends DomainException {

    private final String field;

    public InvalidEmployeeDataException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String field() {
        return field;
    }
}
