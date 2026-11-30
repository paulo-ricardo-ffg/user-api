package com.user.userapi.adapter.in.web;

import com.user.userapi.adapter.out.security.JwtAccessTokenIssuer;
import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.port.in.LoadAuthenticatedUserUseCase;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.infrastructure.JwtConfiguration;
import com.user.userapi.infrastructure.SecurityConfiguration;
import com.user.userapi.support.MutableClock;
import com.user.userapi.support.TestJwtKeys;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * Configuração de teste dos {@code @WebMvcTest} (design 002, "Estratégia de testes"): importa a cadeia real
 * ({@link SecurityConfiguration}, conversor, entry point e handler) e monta o decoder com a mesma fábrica de
 * produção ({@link JwtConfiguration#decoder}), com a chave gerada em memória ({@link TestJwtKeys}) e um
 * {@link MutableClock} parado em {@link #NOW}.
 *
 * <p>O {@link LoadAuthenticatedUserUseCase} padrão reconhece só a sessão {@link #SESSION_ID} do {@code ADMIN}
 * fictício {@link #ADMIN_ID}, sem troca obrigatória (autoridade {@code PASSWORD_OK}). Testes que precisam de outros
 * cenários substituem o bean com {@code @MockitoBean}.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import(SecurityConfiguration.class)
public class WebSecurityTestConfiguration {

    public static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    public static final String ISSUER = "user-api-teste";
    public static final EmployeeId ADMIN_ID = EmployeeId.of("900000001");
    public static final SessionId SESSION_ID =
        new SessionId(UUID.fromString("6f1c2d3e-4a5b-4c6d-8e7f-0123456789ab"));
    public static final AuthenticatedUser ADMIN =
        new AuthenticatedUser(ADMIN_ID, SESSION_ID, AccountType.ADMIN, null, null, false);

    private static final JwtAccessTokenIssuer TOKENS =
        new JwtAccessTokenIssuer(JwtConfiguration.encoder(TestJwtKeys.keyPair()), ISSUER);

    @Bean
    public MutableClock clock() {
        return new MutableClock(NOW);
    }

    @Bean
    public JwtDecoder jwtDecoder(Clock clock) {
        return JwtConfiguration.decoder(TestJwtKeys.publicKey(), ISSUER, clock);
    }

    @Bean
    public LoadAuthenticatedUserUseCase loadAuthenticatedUserUseCase() {
        return (subject, sessionId) -> ADMIN_ID.value().equals(subject)
            && SESSION_ID.value().toString().equals(sessionId) ? Optional.of(ADMIN) : Optional.empty();
    }

    /** Cabeçalho {@code Authorization} com um access token válido (15 minutos a partir de {@link #NOW}). */
    public static String validBearer() {
        return bearer(ADMIN_ID, SESSION_ID);
    }

    public static String bearer(EmployeeId subject, SessionId sessionId) {
        return "Bearer " + TOKENS.issue(subject, sessionId, NOW, NOW.plus(Duration.ofMinutes(15)));
    }

    /** Token bem assinado, mas vencido 5 minutos antes de {@link #NOW}. */
    public static String expiredBearer() {
        return "Bearer " + TOKENS.issue(ADMIN_ID, SESSION_ID, NOW.minus(Duration.ofMinutes(20)),
            NOW.minus(Duration.ofMinutes(5)));
    }

    /** Token com a forma certa, mas assinado com outra chave RSA. */
    public static String otherKeyBearer() {
        return "Bearer " + new JwtAccessTokenIssuer(JwtConfiguration.encoder(TestJwtKeys.generate(2048)), ISSUER)
            .issue(ADMIN_ID, SESSION_ID, NOW, NOW.plus(Duration.ofMinutes(15)));
    }
}
