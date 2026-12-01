package com.user.userapi.support;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

/**
 * Par de chaves RSA de 2048 bits gerado uma vez por JVM de teste, só em memória (R002-08 CA-02: nenhuma chave é
 * gravada em arquivo do repositório). Expõe a chave privada em base64 (PKCS#8), no mesmo formato da variável
 * {@code APP_SECURITY_JWT_PRIVATE_KEY}, para os testes que sobem o contexto inteiro.
 */
public final class TestJwtKeys {

    private static final KeyPair KEY_PAIR = generate(2048);

    private TestJwtKeys() {
    }

    public static KeyPair keyPair() {
        return KEY_PAIR;
    }

    public static RSAPublicKey publicKey() {
        return (RSAPublicKey) KEY_PAIR.getPublic();
    }

    /** Chave privada em PKCS#8 base64 numa linha (formato da variável de ambiente). */
    public static String privateKeyBase64() {
        return Base64.getEncoder().encodeToString(KEY_PAIR.getPrivate().getEncoded());
    }

    /** Gera outro par RSA com o tamanho pedido (para testes de chave diferente ou fraca). */
    public static KeyPair generate(int bits) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(bits);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
