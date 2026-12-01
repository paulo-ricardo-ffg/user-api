package com.user.userapi.support;

import java.util.UUID;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * Propriedades de segurança para os testes que sobem a aplicação inteira (design 002, "Estratégia de testes").
 *
 * <p>A chave privada do JWT é gerada em memória ({@link TestJwtKeys}) e a senha inicial do primeiro ADMIN é sorteada
 * a cada JVM de teste, dentro das regras do R002-18 (12 a 64 caracteres, até 72 bytes). Nenhum dos dois valores é
 * gravado em arquivo (R002-08 CA-02, R002-21 CA-07) nem impresso pelos testes.
 */
public final class TestSecurityProperties {

    /** Senha inicial fictícia do primeiro ADMIN criado na subida (51 caracteres ASCII). */
    public static final String INITIAL_ADMIN_PASSWORD = "Senha-Ficticia-Admin-" + UUID.randomUUID();

    private TestSecurityProperties() {
    }

    /** Registra a chave privada do JWT e a senha inicial do ADMIN no {@code @DynamicPropertySource} do teste. */
    public static void register(DynamicPropertyRegistry registry) {
        registry.add("app.security.jwt.private-key", TestJwtKeys::privateKeyBase64);
        registry.add("app.security.admin.initial-password", () -> INITIAL_ADMIN_PASSWORD);
    }
}
