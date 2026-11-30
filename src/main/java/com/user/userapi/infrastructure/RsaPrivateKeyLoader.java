package com.user.userapi.infrastructure;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Lê a chave privada RSA do JWT a partir do texto da variável {@value #VARIABLE} (R002-08).
 *
 * <p>Aceita PKCS#8 em base64 numa linha e também o formato PEM completo (com as linhas de cabeçalho e rodapé
 * BEGIN/END). A chave pública é derivada da própria chave privada (parâmetros CRT), o que dispensa uma segunda
 * variável.
 *
 * <p>Toda falha lança {@link IllegalStateException} com mensagem fixa que cita a variável e nunca o valor. A exceção
 * original da JDK não é encadeada como causa, para que nenhum trecho da entrada apareça no stack trace.
 */
public final class RsaPrivateKeyLoader {

    static final String VARIABLE = "APP_SECURITY_JWT_PRIVATE_KEY";
    static final int MINIMUM_KEY_BITS = 2048;

    static final String BLANK_MESSAGE = "A variável de ambiente " + VARIABLE
        + " está vazia. Informe a chave privada RSA (PKCS#8, base64).";
    static final String INVALID_MESSAGE = VARIABLE + " não contém uma chave privada RSA PKCS#8 válida.";
    static final String TOO_SMALL_MESSAGE = "A chave de " + VARIABLE + " tem menos de " + MINIMUM_KEY_BITS
        + " bits.";

    /** Linhas de cabeçalho e rodapé do PEM (cinco hifens, BEGIN ou END, o tipo e mais cinco hifens). */
    private static final Pattern PEM_BOUNDARY = Pattern.compile("-{5}(BEGIN|END) [A-Z0-9 ]+-{5}");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private RsaPrivateKeyLoader() {
    }

    /**
     * Converte o texto da variável no par de chaves (pública derivada + privada).
     *
     * @throws IllegalStateException com mensagem fixa, sem o valor recebido
     */
    public static KeyPair load(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalStateException(BLANK_MESSAGE);
        }
        RSAPrivateCrtKey privateKey = parsePrivateKey(text);
        if (privateKey.getModulus().bitLength() < MINIMUM_KEY_BITS) {
            throw new IllegalStateException(TOO_SMALL_MESSAGE);
        }
        return new KeyPair(derivePublicKey(privateKey.getModulus(), privateKey.getPublicExponent()), privateKey);
    }

    private static RSAPrivateCrtKey parsePrivateKey(String text) {
        String base64 = WHITESPACE.matcher(PEM_BOUNDARY.matcher(text).replaceAll("")).replaceAll("");
        PrivateKey key;
        try {
            byte[] der = Base64.getDecoder().decode(base64);
            key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (GeneralSecurityException | RuntimeException invalid) {
            // Sem encadear a causa: a mensagem da JDK poderia conter parte da entrada.
            throw new IllegalStateException(INVALID_MESSAGE);
        }
        if (!(key instanceof RSAPrivateCrtKey crtKey)) {
            throw new IllegalStateException(INVALID_MESSAGE);
        }
        return crtKey;
    }

    private static PublicKey derivePublicKey(BigInteger modulus, BigInteger publicExponent) {
        try {
            return KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(modulus, publicExponent));
        } catch (GeneralSecurityException | RuntimeException invalid) {
            throw new IllegalStateException(INVALID_MESSAGE);
        }
    }
}
