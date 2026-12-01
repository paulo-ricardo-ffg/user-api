package com.user.userapi.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.support.TestJwtKeys;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * T15 (R002-08 CA-01, CA-03): leitura da chave privada do JWT. Todas as chaves são geradas no próprio teste.
 */
class RsaPrivateKeyLoaderTest {

    private static final String VARIABLE = "APP_SECURITY_JWT_PRIVATE_KEY";

    private static String base64(KeyPair pair) {
        return Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
    }

    /** Monta o PEM completo em tempo de execução (cabeçalho, base64 quebrado em 64 colunas e rodapé). */
    private static String pem(KeyPair pair) {
        String marker = "PRIVATE KEY";
        String body = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(pair.getPrivate().getEncoded());
        return "-----BEGIN " + marker + "-----\n" + body + "\n-----END " + marker + "-----\n";
    }

    // R002-08 CA-01: vazia ou só espaços -> mensagem que cita a variável
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\n\t"})
    void blankFailsNamingVariable(String value) {
        assertThatThrownBy(() -> RsaPrivateKeyLoader.load(value))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining(VARIABLE)
            .hasMessageContaining("vazia")
            .hasNoCause();
    }

    static Stream<String> invalidKeys() throws Exception {
        KeyPairGenerator ec = KeyPairGenerator.getInstance("EC");
        ec.initialize(256);
        String ecKey = Base64.getEncoder().encodeToString(ec.generateKeyPair().getPrivate().getEncoded());
        RSAPublicKey publicKey = TestJwtKeys.publicKey();
        return Stream.of(
            "nao-e-base64-%%%-lixo-ficticio",
            Base64.getEncoder().encodeToString("texto qualquer ficticio".getBytes()),
            ecKey,
            // chave pública no lugar da privada
            Base64.getEncoder().encodeToString(publicKey.getEncoded()));
    }

    // R002-08 CA-03: lixo, chave EC ou chave pública -> mensagem fixa, sem ecoar a entrada nem encadear a causa
    @ParameterizedTest
    @MethodSource("invalidKeys")
    void garbageOrEcKeyFailsWithoutEchoingInput(String value) {
        assertThatThrownBy(() -> RsaPrivateKeyLoader.load(value))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(RsaPrivateKeyLoader.INVALID_MESSAGE)
            .hasMessageContaining(VARIABLE)
            .hasNoCause()
            .satisfies(error -> {
                assertThat(error.getMessage()).doesNotContain(value);
                assertThat(error.getMessage()).doesNotContain(value.substring(0, Math.min(12, value.length())));
            });
    }

    // R002-08 CA-03: RSA abaixo de 2048 bits é recusada
    @Test
    void keyBelow2048BitsFails() {
        String weak = base64(TestJwtKeys.generate(1024));

        assertThatThrownBy(() -> RsaPrivateKeyLoader.load(weak))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(RsaPrivateKeyLoader.TOO_SMALL_MESSAGE)
            .hasMessageContaining(VARIABLE)
            .hasMessageContaining("2048")
            .hasNoCause();
    }

    // Design: base64 PKCS#8 numa linha e PEM completo são aceitos e dão a mesma chave
    @Test
    void acceptsBase64AndFullPem() {
        KeyPair original = TestJwtKeys.keyPair();

        KeyPair fromBase64 = RsaPrivateKeyLoader.load(base64(original));
        KeyPair fromPem = RsaPrivateKeyLoader.load(pem(original));
        KeyPair withSurroundingSpaces = RsaPrivateKeyLoader.load("  " + base64(original) + "\n");

        assertThat(fromBase64.getPrivate().getEncoded()).isEqualTo(original.getPrivate().getEncoded());
        assertThat(fromPem.getPrivate().getEncoded()).isEqualTo(original.getPrivate().getEncoded());
        assertThat(withSurroundingSpaces.getPrivate().getEncoded()).isEqualTo(original.getPrivate().getEncoded());
        assertThat(RsaPrivateKeyLoader.load(base64(TestJwtKeys.generate(3072))).getPrivate())
            .isInstanceOf(RSAPrivateCrtKey.class);
    }

    // Design: a chave pública é derivada da privada (dispensa uma segunda variável)
    @Test
    void derivesPublicKey() {
        KeyPair original = TestJwtKeys.keyPair();

        KeyPair loaded = RsaPrivateKeyLoader.load(base64(original));

        RSAPublicKey derived = (RSAPublicKey) loaded.getPublic();
        RSAPublicKey expected = (RSAPublicKey) original.getPublic();
        assertThat(derived.getModulus()).isEqualTo(expected.getModulus());
        assertThat(derived.getPublicExponent()).isEqualTo(expected.getPublicExponent());
        assertThat(derived.getEncoded()).isEqualTo(expected.getEncoded());
        assertThat(derived.getModulus().bitLength()).isEqualTo(2048);
        assertThat(derived.getPublicExponent()).isEqualTo(BigInteger.valueOf(65537));
    }
}
