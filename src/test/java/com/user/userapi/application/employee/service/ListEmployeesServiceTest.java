package com.user.userapi.application.employee.service;

import static com.user.userapi.support.TestActors.TECNOLOGIA;
import static com.user.userapi.support.TestActors.admin;
import static com.user.userapi.support.TestActors.employee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.authorization.ListingScope;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ListEmployeesServiceTest {

    /** Alcance do ADMIN, escrito a partir da seção 5: todos os cargos, qualquer departamento, sem "si mesmo". */
    private static final ListingScope ADMIN_SCOPE = new ListingScope(null, Set.of(Role.values()), null);

    @Mock
    private EmployeeRepository employeeRepository;

    private ListEmployeesService service;

    @BeforeEach
    void setUp() {
        service = new ListEmployeesService(employeeRepository);
    }

    private static Employee sampleEmployee() {
        return Employee.register(EmployeeId.of("123456789"), "Ana Souza",
            Email.of("ana@itau-unibanco.com.br", "itau-unibanco.com.br"), new Department("Tecnologia"),
            Role.COORD, Instant.parse("2026-11-28T12:00:00Z"));
    }

    // R001-09 CA-01: sem filtro de status -> só funcionários ACTIVE são buscados
    @Test
    void defaultsStatusToActive() {
        PageQuery page = new PageQuery(0, 20);
        PageResult<Employee> expected = new PageResult<>(List.of(sampleEmployee()), 1, 0, 20);
        when(employeeRepository.search(any(), any(), eq(page))).thenReturn(expected);

        PageResult<Employee> result =
            service.list(admin(), new EmployeeSearchCriteria(null, null, null, null, null), page);

        ArgumentCaptor<EmployeeSearchCriteria> criteria = ArgumentCaptor.forClass(EmployeeSearchCriteria.class);
        verify(employeeRepository).search(criteria.capture(), any(), eq(page));
        assertThat(criteria.getValue().status()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(result).isSameAs(expected);
    }

    // R001-09 CA-03..CA-06, R001-10 CA-05: filtros e página são delegados ao repositório (o filtro ocorre no banco)
    @Test
    void passesFiltersAndPageToRepository() {
        EmployeeSearchCriteria criteria =
            new EmployeeSearchCriteria("sou", "ana", "Tecnologia", Role.COORD, EmployeeStatus.INACTIVE);
        PageQuery page = new PageQuery(2, 50);
        PageResult<Employee> expected = new PageResult<>(List.of(), 0, 2, 50);
        when(employeeRepository.search(criteria, ADMIN_SCOPE, page)).thenReturn(expected);

        PageResult<Employee> result = service.list(admin(), criteria, page);

        verify(employeeRepository).search(criteria, ADMIN_SCOPE, page);
        verifyNoMoreInteractions(employeeRepository);
        assertThat(result).isSameAs(expected);
    }

    // R003-04 CA-01 a CA-03: para ativos, o repositório recebe o alcance de consulta do ator (seção 5)
    @Test
    void passesScopeFromPolicyForStatus() {
        EmployeeSearchCriteria active = new EmployeeSearchCriteria(null, null, null, null, EmployeeStatus.ACTIVE);
        PageQuery page = new PageQuery(0, 20);

        assertThat(scopeFor(employee("100000001", Role.TEAM_MEMBER, TECNOLOGIA), active, page))
            .isEqualTo(new ListingScope(EmployeeId.of("100000001"), Set.of(), null));
        assertThat(scopeFor(employee("200000001", Role.COORD, TECNOLOGIA), active, page))
            .isEqualTo(new ListingScope(EmployeeId.of("200000001"), Set.of(Role.TEAM_MEMBER), TECNOLOGIA));
        assertThat(scopeFor(employee("300000001", Role.MANAGER, TECNOLOGIA), active, page))
            .isEqualTo(new ListingScope(EmployeeId.of("300000001"), Set.of(Role.values()), null));
        assertThat(scopeFor(admin(), active, page)).isEqualTo(ADMIN_SCOPE);
    }

    // R003-04 CA-04, R003-02 CA-05: inativos só para quem os gerencia, sem "si mesmo"
    @Test
    void inactiveListingUsesManageableScope() {
        EmployeeSearchCriteria inactive = new EmployeeSearchCriteria(null, null, null, null, EmployeeStatus.INACTIVE);
        PageQuery page = new PageQuery(0, 20);

        ListingScope teamMember = scopeFor(employee("100000001", Role.TEAM_MEMBER, TECNOLOGIA), inactive, page);
        assertThat(teamMember.isEmpty()).isTrue();
        assertThat(scopeFor(employee("200000001", Role.COORD, TECNOLOGIA), inactive, page))
            .isEqualTo(new ListingScope(null, Set.of(Role.TEAM_MEMBER), TECNOLOGIA));
        assertThat(scopeFor(employee("300000001", Role.MANAGER, TECNOLOGIA), inactive, page))
            .isEqualTo(new ListingScope(null, Set.of(Role.TEAM_MEMBER, Role.COORD), null));
        assertThat(scopeFor(admin(), inactive, page)).isEqualTo(ADMIN_SCOPE);
    }

    private ListingScope scopeFor(AuthenticatedUser actor, EmployeeSearchCriteria criteria, PageQuery page) {
        clearInvocations(employeeRepository);
        when(employeeRepository.search(any(), any(), any())).thenReturn(new PageResult<>(List.of(), 0, 0, 20));
        service.list(actor, criteria, page);
        ArgumentCaptor<ListingScope> scope = ArgumentCaptor.forClass(ListingScope.class);
        verify(employeeRepository).search(eq(criteria), scope.capture(), eq(page));
        return scope.getValue();
    }
}
