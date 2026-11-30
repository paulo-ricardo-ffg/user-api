package com.user.userapi.application.employee.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import com.user.userapi.support.RecordingTransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DeactivateEmployeeServiceTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant CREATED = Instant.parse("2026-11-01T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
    private static final EmployeeId ID = EmployeeId.of("123456789");

    @Mock
    private EmployeeRepository employeeRepository;

    @Mock
    private SessionRepository sessionRepository;

    private RecordingTransactionRunner transactionRunner;

    private DeactivateEmployeeService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = new DeactivateEmployeeService(employeeRepository, sessionRepository, transactionRunner,
            Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Employee persisted(EmployeeStatus status) {
        return Employee.restore(ID, "Ana Souza", Email.of("ana@itau-unibanco.com.br", DOMAIN),
            new Department("Tecnologia"), Role.TEAM_MEMBER, status, CREATED, CREATED, 0L);
    }

    // R001-11 CA-01: funcionário ativo vira INACTIVE e é salvo com update (nunca apagado, CA-04)
    @Test
    void deactivatesActiveEmployee() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.ACTIVE)));
        when(employeeRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.deactivate("123456789");

        ArgumentCaptor<Employee> updated = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).update(updated.capture());
        assertThat(updated.getValue().id()).isEqualTo(ID);
        assertThat(updated.getValue().status()).isEqualTo(EmployeeStatus.INACTIVE);
        assertThat(updated.getValue().updatedAt()).isEqualTo(NOW);
        assertThat(updated.getValue().createdAt()).isEqualTo(CREATED);
        verify(employeeRepository, never()).saveNew(any());
    }

    // R001-11 CA-02: id inexistente -> não encontrado, nada é atualizado
    @Test
    void notFoundWhenMissing() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deactivate("123456789"))
            .isInstanceOf(EmployeeNotFoundException.class);

        verify(employeeRepository, never()).update(any());
    }

    // R001-11 CA-02: já inativo -> mesma resposta de inexistente, nada é atualizado
    @Test
    void notFoundWhenAlreadyInactive() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.INACTIVE)));

        assertThatThrownBy(() -> service.deactivate("123456789"))
            .isInstanceOf(EmployeeNotFoundException.class);

        verify(employeeRepository, never()).update(any());
    }

    // R001-11 CA-03: id que não tem 9 dígitos -> não encontrado, o repositório nunca é consultado
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"12345678", "1234567890", "012345678", "abcdefghi", "12345678a"})
    void notFoundWhenIdFormatInvalid(String rawId) {
        assertThatThrownBy(() -> service.deactivate(rawId))
            .isInstanceOf(EmployeeNotFoundException.class);

        verifyNoInteractions(employeeRepository, sessionRepository);
    }

    // R001-11 CA-05: colisão de version informada pelo repositório é propagada (-> 409)
    @Test
    void propagatesConcurrentUpdate() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.ACTIVE)));
        when(employeeRepository.update(any())).thenThrow(new EmployeeConcurrentUpdateException());

        assertThatThrownBy(() -> service.deactivate("123456789"))
            .isInstanceOf(EmployeeConcurrentUpdateException.class);

        // A revogação não acontece, e a transação é desfeita.
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }

    // R002-17 CA-01: exclusão e revogação de todas as sessões da conta na mesma transação, nessa ordem
    @Test
    void revokesAllSessionsInSameTransaction() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.ACTIVE)));
        when(employeeRepository.update(any())).thenAnswer(invocation -> {
            transactionRunner.record("employee.update");
            return invocation.getArgument(0);
        });
        doAnswer(invocation -> {
            transactionRunner.record("sessions.revokeAll");
            return 2;
        }).when(sessionRepository).revokeAllActiveByAccount(ID, RevocationReason.EMPLOYEE_DEACTIVATED, NOW);

        service.deactivate("123456789");

        verify(sessionRepository).revokeAllActiveByAccount(ID, RevocationReason.EMPLOYEE_DEACTIVATED, NOW);
        assertThat(transactionRunner.events())
            .containsExactly("begin", "employee.update@tx", "sessions.revokeAll@tx", "commit");
    }

    // Registro sem conta (sandbox): a revogação afeta 0 sessões e a exclusão continua valendo
    @Test
    void employeeWithoutAccountIsDeactivatedNormally() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.ACTIVE)));
        when(employeeRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(sessionRepository.revokeAllActiveByAccount(ID, RevocationReason.EMPLOYEE_DEACTIVATED, NOW))
            .thenReturn(0);

        service.deactivate("123456789");

        verify(employeeRepository).update(any());
        assertThat(transactionRunner.events()).containsExactly("begin", "commit");
    }

    // Não encontrado: nenhuma sessão é revogada
    @Test
    void notFoundRevokesNothing() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deactivate("123456789")).isInstanceOf(EmployeeNotFoundException.class);

        verifyNoInteractions(sessionRepository);
    }
}
