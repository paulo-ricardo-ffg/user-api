package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.activeEmployee;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.EmployeeOperationForbiddenException;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.domain.employee.EmployeeAlreadyActiveException;
import com.user.userapi.domain.employee.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T16 (spec 003): contrato de {@code POST /employees/{id}/reactivate} (R003-12) e
 * {@code POST /employees/{id}/password-reset} (R003-13): 200 com o registro e a senha temporária, sempre com
 * {@code Cache-Control: no-store} (R003-18 CA-01); erros em Problem Details sem a senha.
 */
@WebMvcTest(EmployeeController.class)
@Import(ValidBearerTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class EmployeeControllerCredentialsTest {

    /** Senha temporária fictícia devolvida pelos casos de uso falsos. */
    private static final TemporaryPassword TEMPORARY = new TemporaryPassword("TemporariaFicticia20");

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

    private static EmployeeWithTemporaryPassword result() {
        return new EmployeeWithTemporaryPassword(activeEmployee("123456789", "Ana Souza",
            "ana.souza@itau-unibanco.com.br", "Tecnologia", Role.TEAM_MEMBER), TEMPORARY);
    }

    /** 200 com os seis campos do registro, a senha temporária e no-store; sem Location nem hash. */
    private static void expectRecordWithTemporaryPassword(ResultActions response) throws Exception {
        response.andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
            .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
            .andExpect(jsonPath("$.id").value("123456789"))
            .andExpect(jsonPath("$.name").value("Ana Souza"))
            .andExpect(jsonPath("$.email").value("ana.souza@itau-unibanco.com.br"))
            .andExpect(jsonPath("$.department").value("Tecnologia"))
            .andExpect(jsonPath("$.role").value("TEAM_MEMBER"))
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.temporaryPassword").value(TEMPORARY.value()))
            .andExpect(jsonPath("$.length()").value(7))
            .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    /** Erro sem senha temporária e sem no-store obrigatório de senha (o corpo não tem segredo). */
    private static void expectNoTemporaryPassword(ResultActions response) throws Exception {
        response.andExpect(jsonPath("$.temporaryPassword").doesNotExist())
            .andExpect(jsonPath("$.errors").doesNotExist());
    }

    // R003-12 CA-01, CA-02, R003-18 CA-01: 200 com o registro reativado, a senha temporária e no-store; corpo
    // enviado é ignorado
    @Test
    void reactivateReturns200WithTemporaryPasswordAndNoStore() throws Exception {
        when(reactivateEmployeeUseCase.reactivate(any(), any())).thenReturn(result());

        expectRecordWithTemporaryPassword(mockMvc.perform(post("/employees/{id}/reactivate", "123456789")));
        expectRecordWithTemporaryPassword(mockMvc.perform(post("/employees/{id}/reactivate", "123456789")
            .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"ACTIVE\"}")));

        verify(reactivateEmployeeUseCase, times(2))
            .reactivate(WebSecurityTestConfiguration.ADMIN, "123456789");
    }

    // R003-12 CA-03, R003-19 CA-03: registro já ativo -> 409; colisão de versão também -> 409
    @Test
    void reactivateAlreadyActiveReturns409() throws Exception {
        doThrow(new EmployeeAlreadyActiveException()).when(reactivateEmployeeUseCase).reactivate(any(), any());

        ResultActions alreadyActive = mockMvc.perform(post("/employees/{id}/reactivate", "123456789"));

        expectProblem(alreadyActive, 409);
        alreadyActive.andExpect(jsonPath("$.title").value("Conflito"))
            .andExpect(jsonPath("$.detail").value("O funcionário já está ativo."));
        expectNoTemporaryPassword(alreadyActive);

        doThrow(new EmployeeConcurrentUpdateException()).when(reactivateEmployeeUseCase).reactivate(any(), any());
        ResultActions concurrent = mockMvc.perform(post("/employees/{id}/reactivate", "123456789"));
        expectProblem(concurrent, 409);
        expectNoTemporaryPassword(concurrent);
    }

    // R003-12 CA-04 a CA-06, R003-19: 403 e 404 da reativação também são Problem Details sem senha
    @Test
    void reactivateForbiddenOrNotFoundHasNoPassword() throws Exception {
        doThrow(new EmployeeOperationForbiddenException()).when(reactivateEmployeeUseCase).reactivate(any(), any());
        ResultActions forbidden = mockMvc.perform(post("/employees/{id}/reactivate", "123456789"));
        expectProblem(forbidden, 403);
        expectNoTemporaryPassword(forbidden);

        doThrow(new EmployeeNotFoundException()).when(reactivateEmployeeUseCase).reactivate(any(), any());
        ResultActions notFound = mockMvc.perform(post("/employees/{id}/reactivate", "abc"));
        expectProblem(notFound, 404);
        notFound.andExpect(jsonPath("$.detail").value("Funcionário não encontrado."));
        expectNoTemporaryPassword(notFound);
    }

    // R003-13 CA-01, CA-02, R003-18 CA-01: 200 com o registro, a senha temporária nova e no-store
    @Test
    void passwordResetReturns200WithTemporaryPasswordAndNoStore() throws Exception {
        when(resetEmployeePasswordUseCase.resetPassword(any(), any())).thenReturn(result());

        expectRecordWithTemporaryPassword(mockMvc.perform(post("/employees/{id}/password-reset", "123456789")));

        verify(resetEmployeePasswordUseCase).resetPassword(WebSecurityTestConfiguration.ADMIN, "123456789");
    }

    // R003-13 CA-04, CA-05, R003-19 CA-01: a política nega (inclusive a própria senha) -> 403 genérico; 404 igual
    // ao de inexistente
    @Test
    void passwordResetForbiddenReturns403() throws Exception {
        doThrow(new EmployeeOperationForbiddenException()).when(resetEmployeePasswordUseCase).resetPassword(any(), any());

        ResultActions forbidden = mockMvc.perform(post("/employees/{id}/password-reset", "123456789"));

        expectProblem(forbidden, 403);
        forbidden.andExpect(jsonPath("$.title").value("Acesso negado"))
            .andExpect(jsonPath("$.detail").value("Você não tem permissão para esta operação."));
        expectNoTemporaryPassword(forbidden);

        doThrow(new EmployeeNotFoundException()).when(resetEmployeePasswordUseCase).resetPassword(any(), any());
        ResultActions notFound = mockMvc.perform(post("/employees/{id}/password-reset", "123456789"));
        expectProblem(notFound, 404);
        expectNoTemporaryPassword(notFound);
    }
}
