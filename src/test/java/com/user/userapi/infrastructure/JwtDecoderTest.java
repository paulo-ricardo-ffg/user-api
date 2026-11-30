package com.user.userapi.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.user.userapi.adapter.out.security.JwtAccessTokenIssuer;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.support.MutableClock;
import com.user.userapi.support.TestJwtKeys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * T15 (R002-07 CA-03, CA-04): o decoder de produção ({@link JwtConfiguration#decoder}) aceita só RS256 com a chave
 * configurada e o emissor certo, e confere o tempo com o relógio injetado, sem tolerância.
 */
class JwtDecoderTest {

    private static final String ISSUER = "user-api-teste";
    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final EmployeeId SUBJECT = EmployeeId.of("123456789");
    private static final SessionId SESSION = new SessionId(UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e"));

    private static final JwtAccessTokenIssuer ISSUER_WITH_TEST_KEY =
        new JwtAccessTokenIssuer(JwtConfiguration.encoder(TestJwtKeys.keyPair()), ISSUER);

    private static JwtDecoder decoderAt(Instant instant) {
        return JwtConfiguration.decoder(TestJwtKeys.publicKey(), ISSUER, new MutableClock(instant));
    }

    private static String validToken() {
        return ISSUER_WITH_TEST_KEY.issue(SUBJECT, SESSION, NOW, NOW.plus(Duration.ofMinutes(15)));
    }

    private static JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .subject(SUBJECT.value())
            .claim("sid", SESSION.value().toString())
            .issueTime(Date.from(NOW))
            .expirationTime(Date.from(NOW.plus(Duration.ofMinutes(15))));
    }

    /** Troca o payload de um token válido mantendo cabeçalho e assinatura originais. */
    private static String tampered(String token) {
        String[] parts = token.split("\\.");
        String forgedPayload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
            .replace("123456789", "987654321");
        String encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(forgedPayload.getBytes(StandardCharsets.UTF_8));
        return parts[0] + "." + encoded + "." + parts[2];
    }

    static Stream<Arguments> rejectedTokens() throws Exception {
        String expired = ISSUER_WITH_TEST_KEY.issue(SUBJECT, SESSION, NOW.minus(Duration.ofMinutes(20)),
            NOW.minus(Duration.ofMinutes(5)));
        String otherKey = new JwtAccessTokenIssuer(JwtConfiguration.encoder(TestJwtKeys.generate(2048)), ISSUER)
            .issue(SUBJECT, SESSION, NOW, NOW.plus(Duration.ofMinutes(15)));
        String none = new PlainJWT(claims().build()).serialize();
        SignedJWT hmac = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims().build());
        hmac.sign(new MACSigner(TestJwtKeys.publicKey().getEncoded()));
        String otherIssuer = new JwtAccessTokenIssuer(JwtConfiguration.encoder(TestJwtKeys.keyPair()), "outro-emissor")
            .issue(SUBJECT, SESSION, NOW, NOW.plus(Duration.ofMinutes(15)));
        SignedJWT withoutExpiry = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256),
            claims().expirationTime(null).build());
        withoutExpiry.sign(new RSASSASigner(TestJwtKeys.keyPair().getPrivate()));
        SignedJWT rs512 = new SignedJWT(new JWSHeader(JWSAlgorithm.RS512), claims().build());
        rs512.sign(new RSASSASigner(TestJwtKeys.keyPair().getPrivate()));

        return Stream.of(
            Arguments.of("expirado", expired),
            Arguments.of("assinatura adulterada", tampered(validToken())),
            Arguments.of("outra chave", otherKey),
            Arguments.of("alg none", none),
            Arguments.of("HS256 com a chave pública como segredo", hmac.serialize()),
            Arguments.of("outro emissor", otherIssuer),
            Arguments.of("sem exp", withoutExpiry.serialize()),
            Arguments.of("RS512 (algoritmo diferente do configurado)", rs512.serialize()),
            Arguments.of("não é JWT", "nao-e-um-jwt"));
    }

    // R002-07 CA-03, CA-04, CA-05
    @ParameterizedTest(name = "{0}")
    @MethodSource("rejectedTokens")
    void rejectsExpiredTamperedOtherKeyNoneHmacAndOtherIssuer(String description, String token) {
        assertThat(decoderAt(NOW).decode(validToken()).getSubject()).as("controle: token válido").isEqualTo(
            "123456789");

        assertThatThrownBy(() -> decoderAt(NOW).decode(token)).as(description).isInstanceOf(JwtException.class);
    }

    // R002-07 CA-03, R002-27: o tempo vem do relógio injetado, com tolerância zero (o padrão do Spring seria 60 s)
    @Test
    void usesInjectedClockWithoutSkew() {
        Instant past = Instant.parse("2020-01-01T10:00:00Z");
        Instant expiry = past.plus(Duration.ofMinutes(15));
        String token = ISSUER_WITH_TEST_KEY.issue(SUBJECT, SESSION, past, expiry);

        // Pelo relógio do sistema, este token venceu há anos; pelo relógio injetado, ainda vale.
        assertThat(decoderAt(expiry.minusSeconds(1)).decode(token).getExpiresAt()).isEqualTo(expiry);

        // Um segundo depois da expiração já é recusado (com a tolerância padrão de 60 s seria aceito).
        assertThatThrownBy(() -> decoderAt(expiry.plusSeconds(1)).decode(token)).isInstanceOf(JwtException.class);

        // O mesmo decoder acompanha o relógio quando ele avança.
        MutableClock clock = new MutableClock(expiry.minusSeconds(30));
        JwtDecoder decoder = JwtConfiguration.decoder(TestJwtKeys.publicKey(), ISSUER, clock);
        assertThat(decoder.decode(token).getSubject()).isEqualTo("123456789");
        clock.advance(Duration.ofSeconds(31));
        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
    }
}
