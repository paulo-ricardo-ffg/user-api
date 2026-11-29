package com.user.userapi.application.employee.port.in;

/**
 * Checks whether a department name belongs to the allowed list (exact match).
 */
public interface DepartmentQuery {

    boolean exists(String name);
}
