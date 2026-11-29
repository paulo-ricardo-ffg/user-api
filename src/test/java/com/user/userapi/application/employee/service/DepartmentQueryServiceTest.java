package com.user.userapi.application.employee.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.user.userapi.application.employee.port.out.DepartmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DepartmentQueryServiceTest {

    @Mock
    private DepartmentRepository departmentRepository;

    private DepartmentQueryService service;

    @BeforeEach
    void setUp() {
        service = new DepartmentQueryService(departmentRepository);
    }

    // R001-06 CA-01, CA-02: membership in the fixed list comes from the repository, exact text
    @Test
    void delegatesToRepository() {
        when(departmentRepository.existsByName("Tecnologia")).thenReturn(true);
        when(departmentRepository.existsByName("tecnologia")).thenReturn(false);

        assertThat(service.exists("Tecnologia")).isTrue();
        assertThat(service.exists("tecnologia")).isFalse();

        verify(departmentRepository).existsByName("Tecnologia");
        verify(departmentRepository).existsByName("tecnologia");
    }
}
