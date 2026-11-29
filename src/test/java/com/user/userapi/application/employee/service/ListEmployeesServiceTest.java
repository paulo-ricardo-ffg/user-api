package com.user.userapi.application.employee.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ListEmployeesServiceTest {

    @Mock
    private EmployeeRepository employeeRepository;

    private ListEmployeesService service;

    @BeforeEach
    void setUp() {
        service = new ListEmployeesService(employeeRepository);
    }

    private static Employee employee() {
        return Employee.register(EmployeeId.of("123456789"), "Ana Souza",
            Email.of("ana@itau-unibanco.com.br", "itau-unibanco.com.br"), new Department("Tecnologia"),
            Role.COORD, Instant.parse("2026-11-28T12:00:00Z"));
    }

    // R001-09 CA-01: no status filter -> only ACTIVE employees are searched
    @Test
    void defaultsStatusToActive() {
        PageQuery page = new PageQuery(0, 20);
        PageResult<Employee> expected = new PageResult<>(List.of(employee()), 1, 0, 20);
        when(employeeRepository.search(any(), eq(page))).thenReturn(expected);

        PageResult<Employee> result = service.list(new EmployeeSearchCriteria(null, null, null, null, null), page);

        ArgumentCaptor<EmployeeSearchCriteria> criteria = ArgumentCaptor.forClass(EmployeeSearchCriteria.class);
        verify(employeeRepository).search(criteria.capture(), eq(page));
        assertThat(criteria.getValue().status()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(result).isSameAs(expected);
    }

    // R001-09 CA-03..CA-06, R001-10 CA-05: filters and page are delegated to the repository (filtering happens in the database)
    @Test
    void passesFiltersAndPageToRepository() {
        EmployeeSearchCriteria criteria =
            new EmployeeSearchCriteria("sou", "ana", "Tecnologia", Role.COORD, EmployeeStatus.INACTIVE);
        PageQuery page = new PageQuery(2, 50);
        PageResult<Employee> expected = new PageResult<>(List.of(), 0, 2, 50);
        when(employeeRepository.search(criteria, page)).thenReturn(expected);

        PageResult<Employee> result = service.list(criteria, page);

        verify(employeeRepository).search(criteria, page);
        verifyNoMoreInteractions(employeeRepository);
        assertThat(result).isSameAs(expected);
    }
}
