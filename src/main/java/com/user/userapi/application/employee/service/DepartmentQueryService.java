package com.user.userapi.application.employee.service;

import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import java.util.Objects;

public class DepartmentQueryService implements DepartmentQuery {

    private final DepartmentRepository departmentRepository;

    public DepartmentQueryService(DepartmentRepository departmentRepository) {
        this.departmentRepository = Objects.requireNonNull(departmentRepository, "departmentRepository");
    }

    @Override
    public boolean exists(String name) {
        return departmentRepository.existsByName(name);
    }
}
