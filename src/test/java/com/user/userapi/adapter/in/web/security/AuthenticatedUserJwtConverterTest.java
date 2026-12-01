package com.user.userapi.adapter.in.web.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.port.in.LoadAuthenticatedUserUseCase;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/**
 * T16 (R002-14 CA-03, CA-04): o conversor usa só {@code sub} e {@code sid}; cargo e departamento vêm do banco.
 */
class AuthenticatedUserJwtConverterTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final String SUBJECT = "123456789";
    private static final SessionId SESSION = new SessionId(UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e"));

    private final LoadAuthenticatedUserUseCase loadAuthenticatedUser = mock(LoadAuthenticatedUserUseCase.class);
    private final AuthenticatedUserJwtConverter converter = new AuthenticatedUserJwtConverter(loadAuthenticatedUser);

    private static Jwt.Builder jwt() {
        return Jwt.withTokenValue("token-ficticio")
            .header("alg", "RS256")
            .issuer("user-api")
            .subject(SUBJECT)
            .claim("sid", SESSION.value().toString())
            .issuedAt(NOW)
            .expiresAt(NOW.plusSeconds(900));
    }

    private static AuthenticatedUser teamMember(boolean passwordChangeRequired) {
        return new AuthenticatedUser(EmployeeId.of(SUBJECT), SESSION, AccountType.EMPLOYEE, Role.TEAM_MEMBER,
            new Department("Tecnologia"), passwordChangeRequired);
    }

    // R002-14 CA-04: claims forjados de cargo, departamento e tipo são ignorados; vale o que o banco diz
    @Test
    void ignoresRoleAndDepartmentClaims() {
        when(loadAuthenticatedUser.load(SUBJECT, SESSION.value().toString()))
            .thenReturn(Optional.of(teamMember(false)));
        Jwt forged = jwt()
            .claim("role", "MANAGER")
            .claim("department", "Arquitetura")
            .claim("type", "ADMIN")
            .claim("authorities", "ROLE_ADMIN")
            .claim("scope", "admin")
            .build();

        AbstractAuthenticationToken authentication = converter.convert(forged);

        assertThat(authentication).isInstanceOf(AuthenticatedUserToken.class);
        AuthenticatedUser principal = (AuthenticatedUser) authentication.getPrincipal();
        assertThat(principal.role()).isEqualTo(Role.TEAM_MEMBER);
        assertThat(principal.department()).isEqualTo(new Department("Tecnologia"));
        assertThat(principal.type()).isEqualTo(AccountType.EMPLOYEE);
        assertThat(authentication.getAuthorities()).extracting(GrantedAuthority::getAuthority)
            .containsExactly("PASSWORD_OK");
        assertThat(authentication.isAuthenticated()).isTrue();
        assertThat(authentication.getCredentials()).as("o token não é guardado").isNull();
        assertThat(authentication.getName()).isEqualTo(SUBJECT);
        verify(loadAuthenticatedUser).load(SUBJECT, SESSION.value().toString());
        verifyNoMoreInteractions(loadAuthenticatedUser);
    }

    // R002-19: com troca obrigatória, nenhuma autoridade (só logout e troca de senha passam na cadeia)
    @Test
    void passwordChangeRequiredHasNoAuthority() {
        when(loadAuthenticatedUser.load(any(), any())).thenReturn(Optional.of(teamMember(true)));

        AbstractAuthenticationToken authentication = converter.convert(jwt().build());

        assertThat(authentication.getAuthorities()).isEmpty();
        assertThat(authentication.isAuthenticated()).isTrue();
    }

    // R002-14 CA-01, CA-02: usuário não carregado -> exceção de autenticação genérica (vira 401 no entry point)
    @Test
    void emptyUserBecomesAuthenticationFailure() {
        when(loadAuthenticatedUser.load(any(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> converter.convert(jwt().build()))
            .isInstanceOf(AuthenticationException.class)
            .isInstanceOf(OAuth2AuthenticationException.class)
            .hasNoCause()
            .satisfies(error -> {
                // texto genérico, sem a funcional nem a sessão (nunca chega à resposta; o entry point usa texto fixo)
                String description = ((OAuth2AuthenticationException) error).getError().getDescription();
                assertThat(description).isEqualTo(AuthenticatedUserJwtConverter.FAILURE_MESSAGE);
                assertThat(error.getMessage()).doesNotContain(SUBJECT).doesNotContain(SESSION.value().toString());
                assertThat(description).doesNotContain(SUBJECT).doesNotContain(SESSION.value().toString());
            });
    }

    // Sem sid (ou com sid estranho): o conversor repassa como veio e o caso de uso decide (vazio -> 401)
    @Test
    void missingSessionClaimIsPassedAsNullToUseCase() {
        when(loadAuthenticatedUser.load(SUBJECT, null)).thenReturn(Optional.empty());
        Jwt withoutSession = Jwt.withTokenValue("token-ficticio").header("alg", "RS256").subject(SUBJECT).build();

        assertThatThrownBy(() -> converter.convert(withoutSession)).isInstanceOf(AuthenticationException.class);
        verify(loadAuthenticatedUser).load(SUBJECT, null);
    }

    // Design 002, "Falha de infraestrutura" (revisão de segurança S2/B1): banco fora ao carregar o usuário ->
    // AuthenticationServiceException com texto genérico, sem a mensagem da causa (o entry point responde 500)
    @Test
    void infrastructureFailureBecomesAuthenticationServiceException() {
        DataAccessResourceFailureException databaseDown =
            new DataAccessResourceFailureException("conexao recusada para " + SUBJECT);
        when(loadAuthenticatedUser.load(any(), any())).thenThrow(databaseDown);

        assertThatThrownBy(() -> converter.convert(jwt().build()))
            .isExactlyInstanceOf(AuthenticationServiceException.class)
            .hasCause(databaseDown)
            .satisfies(error -> assertThat(error.getMessage())
                .isEqualTo(AuthenticatedUserJwtConverter.INFRASTRUCTURE_FAILURE_MESSAGE)
                .doesNotContain("conexao recusada")
                .doesNotContain(SUBJECT)
                .doesNotContain("token-ficticio"));
    }

    // Uma exceção de autenticação do caso de uso não é reembrulhada: continua sendo falha de credencial (401)
    @Test
    void authenticationExceptionFromUseCaseIsNotWrapped() {
        InvalidBearerTokenException invalid = new InvalidBearerTokenException("Sessao invalida.");
        when(loadAuthenticatedUser.load(any(), any())).thenThrow(invalid);

        assertThatThrownBy(() -> converter.convert(jwt().build())).isSameAs(invalid);
    }

    // A autenticação não pode ser promovida depois de criada
    @Test
    void tokenCannotBeMarkedAuthenticatedFromOutside() {
        AuthenticatedUserToken token = new AuthenticatedUserToken(teamMember(false));

        assertThatThrownBy(() -> token.setAuthenticated(true)).isInstanceOf(IllegalArgumentException.class);
        token.setAuthenticated(false);
        assertThat(token.isAuthenticated()).isFalse();
    }
}
