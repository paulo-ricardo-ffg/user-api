package com.user.userapi.adapter.out.security;

import com.user.userapi.application.account.port.out.AccessTokenIssuer;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Instant;
import java.util.Objects;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

/**
 * Emite o access token como JWT RS256 (R002-07 CA-01).
 *
 * <p>Claims: {@code iss}, {@code sub} (funcional), {@code sid} (sessão), {@code iat} e {@code exp}. Nada de cargo,
 * departamento, tipo de conta ou nome: tudo isso é relido do banco a cada requisição (R002-14).
 */
public class JwtAccessTokenIssuer implements AccessTokenIssuer {

    /** Nome do claim com o id da sessão. */
    public static final String SESSION_CLAIM = "sid";

    private final JwtEncoder encoder;
    private final String issuer;

    public JwtAccessTokenIssuer(JwtEncoder encoder, String issuer) {
        this.encoder = Objects.requireNonNull(encoder, "encoder");
        this.issuer = Objects.requireNonNull(issuer, "issuer");
    }

    @Override
    public String issue(EmployeeId subject, SessionId sessionId, Instant issuedAt, Instant expiresAt) {
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer(issuer)
            .subject(subject.value())
            .claim(SESSION_CLAIM, sessionId.value().toString())
            .issuedAt(issuedAt)
            .expiresAt(expiresAt)
            .build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
