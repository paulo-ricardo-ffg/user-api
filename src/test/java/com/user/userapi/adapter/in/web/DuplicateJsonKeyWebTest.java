package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebSecurityTestConfiguration.validBearer;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectBadRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.user.userapi.application.account.port.in.ChangePasswordUseCase;
import com.user.userapi.application.account.port.in.LoginUseCase;
import com.user.userapi.application.account.port.in.LogoutUseCase;
import com.user.userapi.application.account.port.in.RefreshSessionUseCase;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T10 (spec 005): JSON com chave repetida é recusado com o 400 de corpo ilegível, antes de qualquer caso de uso
 * (R005-07). Depende de {@code spring.jackson.parser.strict-duplicate-detection: true} no {@code application.yaml},
 * que o {@code @WebMvcTest} carrega junto com a autoconfiguração do Jackson.
 *
 * <p>Os textos esperados vêm do design 005 ("Contratos da API"), não do código. Senha fictícia.
 */
@WebMvcTest({EmployeeController.class, AuthController.class})
@Import(WebSecurityTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
@ExtendWith(OutputCaptureExtension.class)
class DuplicateJsonKeyWebTest {

    private static final String UNREADABLE_DETAIL = "O corpo da requisição está ausente ou não é um JSON válido.";

    /** Valores fictícios distintos em cada ocorrência da chave repetida: nenhum pode voltar na resposta. */
    private static final String FIRST_PASSWORD = "senha-ficticia-primeira-1";
    private static final String SECOND_PASSWORD = "senha-ficticia-segunda-2";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RegisterEmployeeUseCase registerEmployeeUseCase;

    @MockitoBean
    private ListEmployeesUseCase listEmployeesUseCase;

    @MockitoBean
    private DeactivateEmployeeUseCase deactivateEmployeeUseCase;

    @MockitoBean
    private GetEmployeeUseCase getEmployeeUseCase;

    @MockitoBean
    private UpdateEmployeeUseCase updateEmployeeUseCase;

    @MockitoBean
    private ReactivateEmployeeUseCase reactivateEmployeeUseCase;

    @MockitoBean
    private ResetEmployeePasswordUseCase resetEmployeePasswordUseCase;

    @MockitoBean
    private DepartmentQuery departmentQuery;

    @MockitoBean
    private LoginUseCase loginUseCase;

    @MockitoBean
    private RefreshSessionUseCase refreshSessionUseCase;

    @MockitoBean
    private LogoutUseCase logoutUseCase;

    @MockitoBean
    private ChangePasswordUseCase changePasswordUseCase;

    @BeforeEach
    void allDepartmentsExist() {
        when(departmentQuery.exists(anyString())).thenReturn(true);
    }

    /** 400 de corpo ilegível, sem {@code errors} (o mesmo do JSON malformado). */
    private static void expectUnreadableBody(ResultActions result) throws Exception {
        expectBadRequest(result);
        result.andExpect(jsonPath("$.detail").value(UNREADABLE_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(content().string(not(containsString("Duplicate"))));
    }

    // R005-07 CA-01: email duas vezes no POST /employees -> 400 e o caso de uso de cadastro não é chamado
    @Test
    void duplicateEmailOnCreateIs400AndUseCaseNotCalled() throws Exception {
        ResultActions result = mockMvc.perform(post("/employees").header(HttpHeaders.AUTHORIZATION, validBearer())
            .contentType(MediaType.APPLICATION_JSON).content("""
                {"name": "Ana Souza", "email": "ana.souza@itau-unibanco.com.br", "department": "Tecnologia",
                 "role": "COORD", "email": "outra.pessoa@itau-unibanco.com.br"}
                """));

        expectUnreadableBody(result);
        result.andExpect(content().string(not(containsString("outra.pessoa"))));
        verifyNoInteractions(registerEmployeeUseCase);
    }

    // R005-07 CA-02: name duas vezes no PATCH /employees/{id} -> 400 e o caso de uso de alteração não é chamado
    @Test
    void duplicateNameOnPatchIs400AndUseCaseNotCalled() throws Exception {
        ResultActions result = mockMvc.perform(patch("/employees/{id}", "123456789")
            .header(HttpHeaders.AUTHORIZATION, validBearer())
            .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"Ana Lima\", \"name\": \"Ana Costa\"}"));

        expectUnreadableBody(result);
        verifyNoInteractions(updateEmployeeUseCase);
    }

    // R005-07 CA-03: password duas vezes no login -> 400, sem tentativa de login e sem a senha na resposta e no log
    @Test
    void duplicatePasswordOnLoginIs400WithoutAttemptOrEcho(CapturedOutput output) throws Exception {
        ResultActions result = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"id\": \"900000001\", \"password\": \"" + FIRST_PASSWORD + "\", \"password\": \""
                + SECOND_PASSWORD + "\"}"));

        expectUnreadableBody(result);
        result.andExpect(content().string(not(containsString(FIRST_PASSWORD))))
            .andExpect(content().string(not(containsString(SECOND_PASSWORD))));
        verifyNoInteractions(loginUseCase);
        assertThat(output.getAll()).doesNotContain(FIRST_PASSWORD).doesNotContain(SECOND_PASSWORD);
    }
}
