package com.user.userapi.application.employee.port.out;

import com.user.userapi.domain.employee.EmployeeId;

public interface EmployeeIdGenerator {

    EmployeeId next();
}
