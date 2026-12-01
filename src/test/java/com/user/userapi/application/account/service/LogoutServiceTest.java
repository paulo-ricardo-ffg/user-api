package com.user.userapi.application.account.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Testes do logout (R002-15) sem Spring: repositório de sessões dublê e relógio fixo. */
@ExtendWith(MockitoExtension.class)
class LogoutServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final EmployeeId ID = EmployeeId.of("123456789");
    private static final SessionId CURRENT = SessionId.newRandom();

    @Mock
    private SessionRepository sessionRepository;

    private LogoutService service;

    @BeforeEach
    void setUp() {
        service = new LogoutService(sessionRepository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static AuthenticatedUser user() {
        return new AuthenticatedUser(ID, CURRENT, AccountType.EMPLOYEE, Role.TEAM_MEMBER,
            new Department("Tecnologia"), false);
    }

    // R002-15 CA-01, CA-04: revoga só a sessão do token; nenhuma revogação em massa da conta
    @Test
    void revokesOnlyCurrentSession() {
        when(sessionRepository.revoke(CURRENT, RevocationReason.LOGOUT, NOW)).thenReturn(true);

        service.logout(user());

        verify(sessionRepository).revoke(CURRENT, RevocationReason.LOGOUT, NOW);
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());
        verifyNoMoreInteractions(sessionRepository);
    }

    // Idempotência: sessão revogada entre a autenticação e o logout não gera erro
    @Test
    void alreadyRevokedIsIdempotent() {
        when(sessionRepository.revoke(eq(CURRENT), eq(RevocationReason.LOGOUT), eq(NOW))).thenReturn(false);

        assertThatCode(() -> service.logout(user())).doesNotThrowAnyException();

        verify(sessionRepository).revoke(CURRENT, RevocationReason.LOGOUT, NOW);
        verifyNoMoreInteractions(sessionRepository);
    }

    // R002-15 CA-06: conta com troca obrigatória também faz logout
    @Test
    void worksWithPasswordChangeRequired() {
        AuthenticatedUser admin = new AuthenticatedUser(ID, CURRENT, AccountType.ADMIN, null, null, true);

        service.logout(admin);

        verify(sessionRepository).revoke(CURRENT, RevocationReason.LOGOUT, NOW);
    }

    @Test
    void rejectsNullUser() {
        assertThatThrownBy(() -> service.logout(null)).isInstanceOf(NullPointerException.class);
    }
}
