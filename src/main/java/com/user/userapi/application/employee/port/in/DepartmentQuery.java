package com.user.userapi.application.employee.port.in;

/**
 * Verifica se um nome de departamento pertence à lista permitida (comparação exata).
 */
public interface DepartmentQuery {

    boolean exists(String name);
}
