package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.adapter.in.web.ChangePasswordRequest;
import com.user.userapi.adapter.in.web.EmployeeWithTemporaryPasswordResponse;
import com.user.userapi.adapter.in.web.LoginRequest;
import com.user.userapi.adapter.in.web.RefreshRequest;
import com.user.userapi.adapter.in.web.TokenResponse;
import com.user.userapi.application.account.ChangePasswordCommand;
import com.user.userapi.application.account.IssuedTokens;
import com.user.userapi.application.account.LoginCommand;
import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.application.demo.DemoPerson;
import com.user.userapi.application.demo.DemoSeedCommand;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import com.user.userapi.infrastructure.ActuatorSecurityProperties;
import com.user.userapi.infrastructure.AdminBootstrapProperties;
import com.user.userapi.infrastructure.DemoProperties;
import com.user.userapi.infrastructure.JwtProperties;
import com.user.userapi.support.TestJwtKeys;
import java.time.Instant;
import java.util.List;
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
    private static final String TEMPORARY_PASSWORD = "TemporariaFicticia20";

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

    // Spec 003, T06 (R003-18 CA-03): records da application com a senha temporária
    @Test
    void temporaryPasswordRecordsAreMasked() {
        TemporaryPassword temporary = new TemporaryPassword(TEMPORARY_PASSWORD);
        assertThat(temporary.toString()).doesNotContain(TEMPORARY_PASSWORD).contains("***");

        String result = new EmployeeWithTemporaryPassword(employee(), temporary).toString();
        assertThat(result).doesNotContain(TEMPORARY_PASSWORD).contains("***").contains("123456789");
    }

    // Spec 003, T14 (R003-18 CA-03): resposta web com a senha temporária
    @Test
    void temporaryPasswordResponseIsMasked() {
        String response = new EmployeeWithTemporaryPasswordResponse("123456789", "Ana Souza",
            "ana.souza@itau-unibanco.com.br", "Tecnologia", Role.TEAM_MEMBER, EmployeeStatus.ACTIVE,
            TEMPORARY_PASSWORD).toString();

        assertThat(response).doesNotContain(TEMPORARY_PASSWORD).contains("***").contains("123456789");
    }

    // Spec 004, T10 (R004-11 CA-02): o comando da carga do perfil demo mascara as duas senhas
    @Test
    void demoSeedCommandIsMasked() {
        DemoSeedCommand command = new DemoSeedCommand(
            List.of(new DemoPerson("Tiago Moreira", "tiago.moreira", "Tecnologia", Role.TEAM_MEMBER)),
            PASSWORD, OTHER_PASSWORD);

        assertThat(command.toString())
            .doesNotContain(PASSWORD)
            .doesNotContain(OTHER_PASSWORD)
            .contains("employeePassword=***")
            .contains("adminPassword=***")
            .contains("Tiago Moreira");
    }

    // Spec 004, T12 (R004-11 CA-02): as propriedades do perfil demo mascaram as duas senhas
    @Test
    void demoPropertiesAreMasked() {
        String properties = new DemoProperties(PASSWORD, OTHER_PASSWORD,
            List.of(new DemoProperties.Person("Tiago Moreira", "tiago.moreira", "Tecnologia", Role.TEAM_MEMBER)))
            .toString();

        assertThat(properties).doesNotContain(PASSWORD).doesNotContain(OTHER_PASSWORD).contains("***");
    }

    // Spec 006, T02 (R006-05 CA-04): a credencial técnica do Actuator mascara a senha
    @Test
    void actuatorSecurityPropertiesIsMasked() {
        ActuatorSecurityProperties properties = new ActuatorSecurityProperties("tecnico-ficticio", PASSWORD);

        assertThat(properties.toString()).doesNotContain(PASSWORD).contains("***").contains("tecnico-ficticio");
        assertThat(properties.credentials().orElseThrow().toString()).doesNotContain(PASSWORD).contains("***");
    }

    private static Employee employee() {
        return Employee.register(EmployeeId.of("123456789"), "Ana Souza",
            Email.of("ana.souza@itau-unibanco.com.br", "itau-unibanco.com.br"), new Department("Tecnologia"),
            Role.TEAM_MEMBER, Instant.parse("2026-12-01T10:00:00Z"));
    }
}
