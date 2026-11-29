package com.user.userapi.application.employee.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.EmployeeIdGenerationException;
import com.user.userapi.application.employee.RegisterEmployeeCommand;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.InvalidEmployeeDataException;
import com.user.userapi.domain.employee.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RegisterEmployeeServiceTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
    private static final EmployeeId ID_1 = EmployeeId.of("123456789");
    private static final EmployeeId ID_2 = EmployeeId.of("987654321");

    @Mock
    private EmployeeRepository employeeRepository;

    @Mock
    private DepartmentRepository departmentRepository;

    @Mock
    private EmployeeIdGenerator idGenerator;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private RegisterEmployeeService service;

    @BeforeEach
    void setUp() {
        service = new RegisterEmployeeService(employeeRepository, departmentRepository, idGenerator, clock, DOMAIN);
    }

    private static RegisterEmployeeCommand validCommand() {
        return new RegisterEmployeeCommand("  Ana Souza  ", " Ana.Souza@ITAU-UNIBANCO.COM.BR ", "Tecnologia", Role.TEAM_MEMBER);
    }

    private void departmentAndEmailAreFree() {
        when(departmentRepository.existsByName("Tecnologia")).thenReturn(true);
        when(employeeRepository.existsByEmail(any())).thenReturn(false);
    }

    private void saveNewReturnsItsArgument() {
        when(employeeRepository.saveNew(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    // R001-01 CA-01, R001-03 CA-03, R001-04 CA-02, R001-06 CA-01, R001-07 CA-01, R001-08 CA-01
    @Test
    void registersActiveEmployeeWithClockTime() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.existsById(ID_1)).thenReturn(false);
        saveNewReturnsItsArgument();

        Employee result = service.register(validCommand());

        ArgumentCaptor<Employee> saved = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).saveNew(saved.capture());
        assertThat(result).isSameAs(saved.getValue());
        assertThat(result.id()).isEqualTo(ID_1);
        assertThat(result.name()).isEqualTo("Ana Souza");
        assertThat(result.email().value()).isEqualTo("ana.souza@itau-unibanco.com.br");
        assertThat(result.department().name()).isEqualTo("Tecnologia");
        assertThat(result.role()).isEqualTo(Role.TEAM_MEMBER);
        assertThat(result.status()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(result.createdAt()).isEqualTo(NOW);
        assertThat(result.updatedAt()).isEqualTo(NOW);
        assertThat(result.version()).isNull();
    }

    // Design, cadastro flow: department and e-mail are validated before any id is generated
    @Test
    void validatesDepartmentAndEmailBeforeGeneratingId() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.existsById(ID_1)).thenReturn(false);
        saveNewReturnsItsArgument();

        service.register(validCommand());

        InOrder order = inOrder(departmentRepository, employeeRepository, idGenerator);
        order.verify(departmentRepository).existsByName("Tecnologia");
        order.verify(employeeRepository).existsByEmail(Email.of("ana.souza@itau-unibanco.com.br", DOMAIN));
        order.verify(idGenerator).next();
        order.verify(employeeRepository).existsById(ID_1);
        order.verify(employeeRepository).saveNew(any());
    }

    // R001-02 CA-02: generated id already exists -> another one is generated
    @Test
    void retriesWhenGeneratedIdExists() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1, ID_2);
        when(employeeRepository.existsById(ID_1)).thenReturn(true);
        when(employeeRepository.existsById(ID_2)).thenReturn(false);
        saveNewReturnsItsArgument();

        Employee result = service.register(validCommand());

        assertThat(result.id()).isEqualTo(ID_2);
        verify(idGenerator, times(2)).next();
        verify(employeeRepository, times(1)).saveNew(any());
    }

    // R001-02 CA-02: race detected by the primary key on save -> another id is generated
    @Test
    void retriesWhenSaveReportsIdConflict() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1, ID_2);
        when(employeeRepository.existsById(any())).thenReturn(false);
        when(employeeRepository.saveNew(any()))
            .thenThrow(new EmployeeIdAlreadyExistsException())
            .thenAnswer(invocation -> invocation.getArgument(0));

        Employee result = service.register(validCommand());

        assertThat(result.id()).isEqualTo(ID_2);
        verify(idGenerator, times(2)).next();
        verify(employeeRepository, times(2)).saveNew(any());
    }

    // R001-02 CA-03: all 10 attempts collide -> generic failure and nothing is saved
    @Test
    void failsAfterTenCollisionsWithoutSaving() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.existsById(ID_1)).thenReturn(true);

        assertThatThrownBy(() -> service.register(validCommand()))
            .isInstanceOf(EmployeeIdGenerationException.class);

        verify(idGenerator, times(10)).next();
        verify(employeeRepository, never()).saveNew(any());
    }

    // R001-02 CA-03 + design decision: pre-check collisions and PK collisions both count towards the limit of 10
    @Test
    void failsAfterTenMixedCollisions() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.existsById(ID_1)).thenReturn(true, false, true, false, true, false, true, false, true, false);
        when(employeeRepository.saveNew(any())).thenThrow(new EmployeeIdAlreadyExistsException());

        assertThatThrownBy(() -> service.register(validCommand()))
            .isInstanceOf(EmployeeIdGenerationException.class);

        verify(idGenerator, times(10)).next();
        verify(employeeRepository, times(5)).saveNew(any());
    }

    // R001-05 CA-01, CA-02: e-mail already used (the port checks active and inactive employees),
    // compared after normalization (upper case input)
    @Test
    void rejectsEmailAlreadyUsedByActiveOrInactive() {
        when(departmentRepository.existsByName("Tecnologia")).thenReturn(true);
        when(employeeRepository.existsByEmail(Email.of("ana@itau-unibanco.com.br", DOMAIN))).thenReturn(true);
        RegisterEmployeeCommand command =
            new RegisterEmployeeCommand("Ana Souza", "ANA@itau-unibanco.com.br", "Tecnologia", Role.TEAM_MEMBER);

        assertThatThrownBy(() -> service.register(command))
            .isInstanceOf(EmailAlreadyInUseException.class);

        verifyNoInteractions(idGenerator);
        verify(employeeRepository, never()).saveNew(any());
    }

    // R001-06 CA-02: department outside the list -> 400 on field "department", nothing saved
    @Test
    void rejectsUnknownDepartment() {
        when(departmentRepository.existsByName("tecnologia")).thenReturn(false);
        RegisterEmployeeCommand command =
            new RegisterEmployeeCommand("Ana Souza", "ana@itau-unibanco.com.br", "tecnologia", Role.TEAM_MEMBER);

        assertThatThrownBy(() -> service.register(command))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("department"));

        verify(employeeRepository, never()).existsByEmail(any());
        verifyNoInteractions(idGenerator);
        verify(employeeRepository, never()).saveNew(any());
    }

    // R001-04 CA-03: e-mail outside the exact domain is rejected before touching any port
    @Test
    void rejectsEmailFromSubdomainWithoutTouchingPorts() {
        RegisterEmployeeCommand command =
            new RegisterEmployeeCommand("Ana Souza", "ana@rh.itau-unibanco.com.br", "Tecnologia", Role.TEAM_MEMBER);

        assertThatThrownBy(() -> service.register(command))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("email"));

        verifyNoInteractions(departmentRepository, employeeRepository, idGenerator);
    }

    // R001-04 CA-04: the configured domain is honoured by the service
    @Test
    void acceptsEmailFromConfiguredDomain() {
        RegisterEmployeeService otherDomainService =
            new RegisterEmployeeService(employeeRepository, departmentRepository, idGenerator, clock, "example.com");
        when(departmentRepository.existsByName("Tecnologia")).thenReturn(true);
        when(employeeRepository.existsByEmail(any())).thenReturn(false);
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.existsById(ID_1)).thenReturn(false);
        saveNewReturnsItsArgument();
        RegisterEmployeeCommand command =
            new RegisterEmployeeCommand("Ana Souza", "ana@example.com", "Tecnologia", Role.MANAGER);

        Employee result = otherDomainService.register(command);

        assertThat(result.email().value()).isEqualTo("ana@example.com");
        assertThat(result.role()).isEqualTo(Role.MANAGER);
    }

    // R001-03 CA-02: invalid name is rejected by the aggregate and nothing is saved
    @Test
    void rejectsInvalidNameWithoutSaving() {
        when(departmentRepository.existsByName("Tecnologia")).thenReturn(true);
        when(employeeRepository.existsByEmail(any())).thenReturn(false);
        // the name is validated inside Employee.register, which happens after an id is generated
        lenient().when(idGenerator.next()).thenReturn(ID_1);
        lenient().when(employeeRepository.existsById(ID_1)).thenReturn(false);
        RegisterEmployeeCommand command =
            new RegisterEmployeeCommand(" A ", "ana@itau-unibanco.com.br", "Tecnologia", Role.TEAM_MEMBER);

        assertThatThrownBy(() -> service.register(command))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("name"));

        verify(employeeRepository, never()).saveNew(any());
    }
}
