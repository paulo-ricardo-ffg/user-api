package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T19: {@code DELETE /employees/{id}} contract (R001-11).
 */
@WebMvcTest(EmployeeController.class)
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

        verify(deactivateEmployeeUseCase).deactivate("123456789");
    }

    // R001-11 CA-02: missing employee -> 404. The inactive case is covered below: at this layer the use case
    // reports "inactive" with the same EmployeeNotFoundException (a mock for it would repeat this test), and the
    // domain exception, if it ever escapes, must produce the identical answer.
    @Test
    void returns404WhenMissing() throws Exception {
        doThrow(new EmployeeNotFoundException()).when(deactivateEmployeeUseCase).deactivate("123456789");

        expectProblem(mockMvc.perform(delete("/employees/{id}", "123456789")), 404);
    }

    // R001-11 CA-02: already inactive (domain exception, if it ever escapes) -> the very same 404 as "missing"
    @Test
    void returns404WhenDomainReportsAlreadyInactive() throws Exception {
        doThrow(new EmployeeNotFoundException()).when(deactivateEmployeeUseCase).deactivate("111111111");
        doThrow(new EmployeeAlreadyInactiveException()).when(deactivateEmployeeUseCase).deactivate("123456789");

        ResultActions missing = mockMvc.perform(delete("/employees/{id}", "111111111"));
        ResultActions inactive = mockMvc.perform(delete("/employees/{id}", "123456789"));

        expectProblem(inactive, 404);
        String missingDetail = JsonPath.read(missing.andReturn().getResponse().getContentAsString(), "$.detail");
        String inactiveDetail = JsonPath.read(inactive.andReturn().getResponse().getContentAsString(), "$.detail");
        assertThat(inactiveDetail).isEqualTo(missingDetail);
    }

    // R001-11 CA-03: invalid format -> 404 (never 400, so the format does not leak).
    // Note: the use case is mocked, so this test only proves that the path reaches the use case unchanged and
    // that its EmployeeNotFoundException maps to 404. The format check itself is proved by
    // DeactivateEmployeeServiceTest and, end to end, by UserApiApplicationIT#deleteWithInvalidFormatReturns404EndToEnd.
    @ParameterizedTest
    @ValueSource(strings = {"abc", "12345678", "1234567890", "012345678", "12345678a"})
    void returns404ForInvalidFormat(String id) throws Exception {
        doThrow(new EmployeeNotFoundException()).when(deactivateEmployeeUseCase).deactivate(id);

        expectProblem(mockMvc.perform(delete("/employees/{id}", id)), 404);
        verify(deactivateEmployeeUseCase).deactivate(id);
    }

    // R001-11 CA-05
    @Test
    void returns409OnConcurrentUpdate() throws Exception {
        doThrow(new EmployeeConcurrentUpdateException()).when(deactivateEmployeeUseCase).deactivate("123456789");

        expectProblem(mockMvc.perform(delete("/employees/{id}", "123456789")), 409);
    }
}
