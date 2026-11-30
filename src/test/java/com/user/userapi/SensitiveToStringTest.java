package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.adapter.in.web.ChangePasswordRequest;
import com.user.userapi.adapter.in.web.LoginRequest;
import com.user.userapi.adapter.in.web.RefreshRequest;
import com.user.userapi.adapter.in.web.TokenResponse;
import com.user.userapi.application.account.ChangePasswordCommand;
import com.user.userapi.application.account.IssuedTokens;
import com.user.userapi.application.account.LoginCommand;
import com.user.userapi.infrastructure.AdminBootstrapProperties;
import com.user.userapi.infrastructure.JwtProperties;
import com.user.userapi.support.TestJwtKeys;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * R002-24 CA-03: objetos que carregam senha ou token mascaram o valor sensível no {@code toString()}.
 * Os valores abaixo são fictícios e servem só para procurar vazamentos no texto gerado.
 */
class SensitiveToStringTest {

    private static final String PASSWORD = "senha-ficticia-de-teste-1";
    private static final String OTHER_PASSWORD = "outra-senha-ficticia-2";
    private static final String ACCESS_TOKEN = "eyJ.access-token-ficticio.assinatura";
    private static final String REFRESH_TOKEN = "refresh-token-ficticio-0123456789abcdefghijk";

    // T05: records da application (comandos e tokens emitidos)
    @Test
    void applicationRecordsMaskPasswordsAndTokens() {
        String login = new LoginCommand("123456789", PASSWORD).toString();
        assertThat(login).doesNotContain(PASSWORD).contains("123456789").contains("***");

        String change = new ChangePasswordCommand(PASSWORD, OTHER_PASSWORD).toString();
        assertThat(change).doesNotContain(PASSWORD).doesNotContain(OTHER_PASSWORD).contains("***");

        Instant expiry = Instant.parse("2026-11-30T10:15:00Z");
        Instant sessionEnd = Instant.parse("2026-11-30T14:00:00Z");
        String tokens = new IssuedTokens(ACCESS_TOKEN, expiry, REFRESH_TOKEN, sessionEnd, true).toString();
        assertThat(tokens)
            .doesNotContain(ACCESS_TOKEN)
            .doesNotContain(REFRESH_TOKEN)
            .contains("***")
            .contains(expiry.toString())
            .contains(sessionEnd.toString());
    }

    // T15: propriedades de configuração com segredo (chave privada do JWT)
    @Test
    void propertiesMaskSecrets() {
        String privateKey = TestJwtKeys.privateKeyBase64();

        String jwt = new JwtProperties(privateKey, "user-api").toString();

        assertThat(jwt)
            .doesNotContain(privateKey)
            .doesNotContain(privateKey.substring(0, 32))
            .contains("***")
            .contains("user-api");
    }

    // T17: DTOs da web com senha ou token
    @Test
    void webRecordsMaskSecrets() {
        String login = new LoginRequest("123456789", PASSWORD).toString();
        assertThat(login).doesNotContain(PASSWORD).contains("123456789").contains("***");

        String refresh = new RefreshRequest(REFRESH_TOKEN).toString();
        assertThat(refresh).doesNotContain(REFRESH_TOKEN).contains("***");

        String change = new ChangePasswordRequest(PASSWORD, OTHER_PASSWORD).toString();
        assertThat(change).doesNotContain(PASSWORD).doesNotContain(OTHER_PASSWORD).contains("***");

        Instant sessionEnd = Instant.parse("2026-11-30T14:00:00Z");
        String tokens = new TokenResponse(ACCESS_TOKEN, "Bearer", 900, REFRESH_TOKEN, sessionEnd, false).toString();
        assertThat(tokens)
            .doesNotContain(ACCESS_TOKEN)
            .doesNotContain(REFRESH_TOKEN)
            .contains("***")
            .contains("900")
            .contains(sessionEnd.toString());
    }

    // T18: senha inicial do primeiro ADMIN
    @Test
    void adminPropertiesMaskPassword() {
        String admin = new AdminBootstrapProperties(PASSWORD).toString();

        assertThat(admin).doesNotContain(PASSWORD).contains("***");
    }
}
