package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.activeEmployee;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.domain.employee.EmployeeAlreadyInactiveException;
import com.user.userapi.domain.employee.Role;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T16 (spec 003): contrato de {@code GET /employees/{id}} (R003-05). A política e a ordem 404 ficam no caso de uso
 * (testadas no {@code GetEmployeeServiceTest}); aqui o controller só repassa o ator e traduz a resposta.
 */
@WebMvcTest(EmployeeController.class)
@Import(ValidBearerTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class EmployeeControllerGetByIdTest {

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

    // R003-05 CA-01, CA-02: 200 com os seis campos do registro; sem senha, hash, conta, datas nem versão
    @Test
    void returns200WithRecordWithoutAccountData() throws Exception {
        when(getEmployeeUseCase.get(any(), eq("123456789"))).thenReturn(activeEmployee("123456789", "Ana Souza",
            "ana.souza@itau-unibanco.com.br", "Tecnologia", Role.COORD));

        mockMvc.perform(get("/employees/{id}", "123456789"))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.id").value("123456789"))
            .andExpect(jsonPath("$.name").value("Ana Souza"))
            .andExpect(jsonPath("$.email").value("ana.souza@itau-unibanco.com.br"))
            .andExpect(jsonPath("$.department").value("Tecnologia"))
            .andExpect(jsonPath("$.role").value("COORD"))
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.length()").value(6))
            .andExpect(jsonPath("$.temporaryPassword").doesNotExist())
            .andExpect(jsonPath("$.passwordHash").doesNotExist())
            .andExpect(jsonPath("$.passwordChangeRequired").doesNotExist())
            .andExpect(jsonPath("$.version").doesNotExist())
            .andExpect(jsonPath("$.createdAt").doesNotExist())
            .andExpect(header().doesNotExist("Location"));

        verify(getEmployeeUseCase).get(WebSecurityTestConfiguration.ADMIN, "123456789");
    }

    // R003-05 CA-03, R003-19 CA-02: inexistente, formato inválido, inativo, não visível ou do ADMIN -> o caso de uso
    // lança a mesma exceção; a resposta HTTP é idêntica byte a byte, sem eco da funcional
    @Test
    void notFoundIsIdenticalForAnyReason() throws Exception {
        doThrow(new EmployeeNotFoundException()).when(getEmployeeUseCase).get(any(), any());
        doThrow(new EmployeeAlreadyInactiveException()).when(getEmployeeUseCase).get(any(), eq("222222222"));

        List<String> bodies = new ArrayList<>();
        for (String id : List.of("123456789", "000000001", "abc", "12345678901", "222222222")) {
            ResultActions response = mockMvc.perform(get("/employees/{id}", id));
            expectProblem(response, 404);
            response.andExpect(jsonPath("$.title").value("Recurso não encontrado"))
                .andExpect(jsonPath("$.detail").value("Funcionário não encontrado."))
                .andExpect(jsonPath("$.errors").doesNotExist());
            MvcResult result = response.andReturn();
            // O instance traz o caminho pedido; fora dele, nada ecoa a funcional, e o corpo é igual para todos.
            String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8)
                .replace("\"instance\":\"/employees/" + id + "\"", "\"instance\":\"X\"");
            assertThat(body).doesNotContain(id);
            bodies.add(body);
        }
        assertThat(bodies).allSatisfy(body -> assertThat(body).isEqualTo(bodies.get(0)));
    }
}
