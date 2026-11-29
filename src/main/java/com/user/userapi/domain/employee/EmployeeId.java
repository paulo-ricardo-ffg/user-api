package com.user.userapi.domain.employee;

import java.util.regex.Pattern;

/**
 * Functional employee identifier: exactly 9 ASCII digits, no leading zero (100000000-999999999).
 */
public record EmployeeId(String value) {

    private static final Pattern FORMAT = Pattern.compile("[1-9][0-9]{8}");

    public EmployeeId {
        if (!isValid(value)) {
            throw new InvalidEmployeeDataException("id", "A funcional deve ter exatamente 9 dígitos, sem zero à esquerda.");
        }
    }

    public static EmployeeId of(String value) {
        return new EmployeeId(value);
    }

    public static boolean isValid(String value) {
        return value != null && FORMAT.matcher(value).matches();
    }
}
