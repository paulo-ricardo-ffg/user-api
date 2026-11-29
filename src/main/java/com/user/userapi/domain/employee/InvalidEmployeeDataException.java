package com.user.userapi.domain.employee;

/**
 * An employee attribute violates an invariant. Carries the name of the offending field.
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
