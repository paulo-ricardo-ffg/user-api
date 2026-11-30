package com.user.userapi.adapter.out.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jwt.SignedJWT;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.infrastructure.JwtConfiguration;
import com.user.userapi.support.MutableClock;
import com.user.userapi.support.TestJwtKeys;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * T15 (R002-07 CA-01): o access token é um JWT RS256 só com emissor, funcional, sessão e datas.
 */
class JwtAccessTokenIssuerTest {

    private static final String ISSUER = "user-api-teste";
    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final Instant EXPIRY = Instant.parse("2026-11-30T10:15:00Z");
    private static final EmployeeId SUBJECT = EmployeeId.of("123456789");
    private static final SessionId SESSION = new SessionId(UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e"));

    private final JwtAccessTokenIssuer issuer =
        new JwtAccessTokenIssuer(JwtConfiguration.encoder(TestJwtKeys.keyPair()), ISSUER);

    // R002-07 CA-01: RS256, emissor configurado e expiração informada (até 15 minutos)
    @Test
    void issuesRs256WithIssuerSubjectSessionAndExpiry() throws Exception {
        String token = issuer.issue(SUBJECT, SESSION, NOW, EXPIRY);

        SignedJWT parsed = SignedJWT.parse(token);
        assertThat(parsed.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.RS256);

        Jwt decoded = JwtConfiguration.decoder(TestJwtKeys.publicKey(), ISSUER, new MutableClock(NOW)).decode(token);
        assertThat(decoded.getClaimAsString("iss")).isEqualTo(ISSUER);
        assertThat(decoded.getSubject()).isEqualTo("123456789");
        assertThat(decoded.getClaimAsString("sid")).isEqualTo(SESSION.value().toString());
        assertThat(decoded.getIssuedAt()).isEqualTo(NOW);
        assertThat(decoded.getExpiresAt()).isEqualTo(EXPIRY);
    }

    // R002-14 / design: nada de cargo, departamento, tipo ou nome no token
    @Test
    void hasNoRoleOrDepartmentClaims() throws Exception {
        String token = issuer.issue(SUBJECT, SESSION, NOW, EXPIRY);

        assertThat(SignedJWT.parse(token).getJWTClaimsSet().getClaims().keySet())
            .containsExactlyInAnyOrder("iss", "sub", "sid", "iat", "exp");
    }
}
