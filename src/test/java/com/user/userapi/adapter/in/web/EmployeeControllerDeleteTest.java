package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.domain.employee.EmployeeAlreadyInactiveException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T19: contrato de {@code DELETE /employees/{id}} (R001-11).
 */
@WebMvcTest(EmployeeController.class)
@Import(ValidBearerTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class EmployeeControllerDeleteTest {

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

    @BeforeEach
    void departmentListFromMigration() {
        when(departmentQuery.exists(anyString())).thenReturn(true);
    }

    // R001-11 CA-01
    @Test
    void returns204() throws Exception {
        mockMvc.perform(delete("/employees/{id}", "123456789"))
            .andExpect(status().isNoContent())
            .andExpect(content().string(""));

        verify(deactivateEmployeeUseCase).deactivate(eq(WebSecurityTestConfiguration.ADMIN), eq("123456789"));
    }

    // R001-11 CA-02: funcionário inexistente -> 404. O caso inativo é coberto abaixo: nesta camada o caso de uso
    // informa "inativo" com a mesma EmployeeNotFoundException (um mock para isso repetiria este teste), e a
    // exceção de domínio, se um dia escapar, deve produzir a resposta idêntica.
    @Test
    void returns404WhenMissing() throws Exception {
        doThrow(new EmployeeNotFoundException()).when(deactivateEmployeeUseCase).deactivate(any(), eq("123456789"));

        expectProblem(mockMvc.perform(delete("/employees/{id}", "123456789")), 404);
    }

    // R001-11 CA-02: já inativo (exceção de domínio, se um dia escapar) -> exatamente o mesmo 404 de "inexistente"
    @Test
    void returns404WhenDomainReportsAlreadyInactive() throws Exception {
        doThrow(new EmployeeNotFoundException()).when(deactivateEmployeeUseCase).deactivate(any(), eq("111111111"));
        doThrow(new EmployeeAlreadyInactiveException()).when(deactivateEmployeeUseCase).deactivate(any(), eq("123456789"));

        ResultActions missing = mockMvc.perform(delete("/employees/{id}", "111111111"));
        ResultActions inactive = mockMvc.perform(delete("/employees/{id}", "123456789"));

        expectProblem(inactive, 404);
        String missingDetail = JsonPath.read(missing.andReturn().getResponse().getContentAsString(), "$.detail");
        String inactiveDetail = JsonPath.read(inactive.andReturn().getResponse().getContentAsString(), "$.detail");
        assertThat(inactiveDetail).isEqualTo(missingDetail);
    }

    // R001-11 CA-03: formato inválido -> 404 (nunca 400, para não revelar o formato).
    // Observação: o caso de uso é um mock, então este teste só prova que o caminho chega intacto ao caso de uso e
    // que a EmployeeNotFoundException dele vira 404. A checagem do formato é provada por DeactivateEmployeeServiceTest
    // e, de ponta a ponta, por UserApiApplicationIT#deleteWithInvalidFormatReturns404EndToEnd.
    @ParameterizedTest
    @ValueSource(strings = {"abc", "12345678", "1234567890", "012345678", "12345678a"})
    void returns404ForInvalidFormat(String id) throws Exception {
        doThrow(new EmployeeNotFoundException()).when(deactivateEmployeeUseCase).deactivate(any(), eq(id));

        expectProblem(mockMvc.perform(delete("/employees/{id}", id)), 404);
        verify(deactivateEmployeeUseCase).deactivate(eq(WebSecurityTestConfiguration.ADMIN), eq(id));
    }

    // R001-11 CA-05
    @Test
    void returns409OnConcurrentUpdate() throws Exception {
        doThrow(new EmployeeConcurrentUpdateException()).when(deactivateEmployeeUseCase).deactivate(any(), eq("123456789"));

        expectProblem(mockMvc.perform(delete("/employees/{id}", "123456789")), 409);
    }
}
