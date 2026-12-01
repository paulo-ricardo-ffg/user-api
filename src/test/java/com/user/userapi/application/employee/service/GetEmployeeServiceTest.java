package com.user.userapi.application.employee.service;

import static com.user.userapi.support.TestActors.ADMIN_ID;
import static com.user.userapi.support.TestActors.ARQUITETURA;
import static com.user.userapi.support.TestActors.TECNOLOGIA;
import static com.user.userapi.support.TestActors.active;
import static com.user.userapi.support.TestActors.admin;
import static com.user.userapi.support.TestActors.employee;
import static com.user.userapi.support.TestActors.inactive;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** T07: consulta por funcional (R003-05, R003-02, R003-16), sem Spring. */
@ExtendWith(MockitoExtension.class)
class GetEmployeeServiceTest {

    private static final AuthenticatedUser COORD_T = employee("200000001", Role.COORD, TECNOLOGIA);

    @Mock
    private EmployeeRepository employeeRepository;

    private GetEmployeeService service;

    @BeforeEach
    void setUp() {
        service = new GetEmployeeService(employeeRepository);
    }

    private void stored(Employee employee) {
        when(employeeRepository.findById(employee.id())).thenReturn(Optional.of(employee));
    }

    // R003-05 CA-01, CA-02: alvo ativo visível (inclusive o próprio registro) é devolvido
    @Test
    void returnsVisibleActiveEmployee() {
        Employee teamMember = active("100000001", Role.TEAM_MEMBER, TECNOLOGIA);
        Employee self = active("200000001", Role.COORD, TECNOLOGIA);
        stored(teamMember);
        stored(self);

        assertThat(service.get(COORD_T, "100000001")).isSameAs(teamMember);
        assertThat(service.get(COORD_T, "200000001")).isSameAs(self);
        assertThat(service.get(admin(), "100000001")).isSameAs(teamMember);
    }

    // R003-05 CA-03, R003-02 CA-04, CA-05, R003-16 CA-01, CA-02: o mesmo 404 para qualquer motivo
    @Test
    void sameNotFoundForInvalidMissingInactiveOrInvisible() {
        // formato inválido: nem consulta o banco
        assertThatThrownBy(() -> service.get(COORD_T, "12345")).isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.get(COORD_T, null)).isExactlyInstanceOf(EmployeeNotFoundException.class);
        verify(employeeRepository, never()).findById(any());

        // inexistente, inclusive a funcional do ADMIN (que não é funcionário), consultada pelo próprio ADMIN
        when(employeeRepository.findById(EmployeeId.of("999999999"))).thenReturn(Optional.empty());
        when(employeeRepository.findById(ADMIN_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(COORD_T, "999999999"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.get(admin(), ADMIN_ID.value()))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);

        // inativo: 404 até para o ADMIN
        stored(inactive("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        assertThatThrownBy(() -> service.get(admin(), "100000002"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);

        // não visível: TEAM_MEMBER de outro departamento e outro COORD do mesmo departamento
        stored(active("100000003", Role.TEAM_MEMBER, ARQUITETURA));
        stored(active("200000002", Role.COORD, TECNOLOGIA));
        assertThatThrownBy(() -> service.get(COORD_T, "100000003"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.get(COORD_T, "200000002"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
    }

    // Leitura simples: só a porta de leitura é usada
    @Test
    void invalidFormatTouchesNothing() {
        assertThatThrownBy(() -> service.get(admin(), "abcdefghi")).isInstanceOf(EmployeeNotFoundException.class);
        verifyNoInteractions(employeeRepository);
    }
}
