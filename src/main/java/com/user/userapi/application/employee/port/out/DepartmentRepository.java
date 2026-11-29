package com.user.userapi.application.employee.port.out;

public interface DepartmentRepository {

    boolean existsByName(String name);
}
