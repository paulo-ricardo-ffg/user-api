package com.user.userapi.infrastructure;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.user.userapi.adapter.out.security.JwtAccessTokenIssuer;
import com.user.userapi.application.account.port.out.AccessTokenIssuer;
import java.security.KeyPair;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Chave, emissão e validação do JWT (design 002, "Chave e JWT").
 *
 * <p>RS256 com a chave de {@code APP_SECURITY_JWT_PRIVATE_KEY}; a chave pública é derivada da privada. O decoder
 * aceita só RS256 com essa chave (recusa {@code none}, HMAC e outras chaves, R002-07 CA-04), confere o emissor e o
 * tempo com o {@link Clock} da aplicação e tolerância zero (R002-07 CA-03, R002-27).
 *
 * <p>As fábricas estáticas {@link #encoder(KeyPair)} e {@link #decoder(RSAPublicKey, String, Clock)} são as mesmas
 * usadas pelos testes, para que os testes web validem tokens exatamente como a produção.
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfiguration {

    static final String BLANK_ISSUER_MESSAGE = "A variável de ambiente APP_SECURITY_JWT_ISSUER não pode ficar vazia.";

    @Bean
    public KeyPair jwtKeyPair(JwtProperties properties) {
        return RsaPrivateKeyLoader.load(properties.privateKey());
    }

    @Bean
    public JwtEncoder jwtEncoder(KeyPair jwtKeyPair) {
        return encoder(jwtKeyPair);
    }

    @Bean
    public JwtDecoder jwtDecoder(KeyPair jwtKeyPair, JwtProperties properties, Clock clock) {
        return decoder((RSAPublicKey) jwtKeyPair.getPublic(), requireIssuer(properties.issuer()), clock);
    }

    @Bean
    public AccessTokenIssuer accessTokenIssuer(JwtEncoder jwtEncoder, JwtProperties properties) {
        return new JwtAccessTokenIssuer(jwtEncoder, requireIssuer(properties.issuer()));
    }

    /** Encoder Nimbus com um conjunto de uma única chave RSA (privada + pública). */
    public static JwtEncoder encoder(KeyPair keyPair) {
        Objects.requireNonNull(keyPair, "keyPair");
        RSAKey rsaKey = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
            .privateKey((RSAPrivateKey) keyPair.getPrivate())
            .build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsaKey)));
    }

    /**
     * Decoder fixo em RS256 com a chave pública informada. O validador é substituído por inteiro (o
     * {@code NimbusJwtDecoder} não faz checagem de tempo própria), por isso inclui explicitamente:
     * emissor, presença de {@code exp} e expiração com o relógio injetado e tolerância zero.
     */
    public static JwtDecoder decoder(RSAPublicKey publicKey, String issuer, Clock clock) {
        Objects.requireNonNull(publicKey, "publicKey");
        Objects.requireNonNull(clock, "clock");
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(publicKey)
            .signatureAlgorithm(SignatureAlgorithm.RS256)
            .build();
        JwtTimestampValidator timestampValidator = new JwtTimestampValidator(Duration.ZERO);
        timestampValidator.setClock(clock);
        // Sem exp, o JwtTimestampValidator aceitaria o token para sempre; nossos tokens sempre têm exp.
        JwtClaimValidator<Instant> expiryRequired = new JwtClaimValidator<>(JwtClaimNames.EXP, Objects::nonNull);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            new JwtIssuerValidator(requireIssuer(issuer)), expiryRequired, timestampValidator));
        return decoder;
    }

    private static String requireIssuer(String issuer) {
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalStateException(BLANK_ISSUER_MESSAGE);
        }
        return issuer;
    }
}
