package com.user.userapi.domain.employee;

/**
 * Nome do departamento, guardado exatamente como veio (sem normalização). A aplicação verifica, por meio de
 * uma porta, se ele pertence à lista permitida.
 */
public record Department(String name) {

    public static final int MAX_LENGTH = 50;

    public Department {
        if (name == null || name.isBlank()) {
            throw new InvalidEmployeeDataException("department", "O departamento é obrigatório.");
        }
        if (name.length() > MAX_LENGTH) {
            throw new InvalidEmployeeDataException("department", "O departamento deve ter no máximo 50 caracteres.");
        }
    }
}
