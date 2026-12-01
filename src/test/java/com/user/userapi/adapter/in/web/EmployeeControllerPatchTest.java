package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.DEPARTMENTS;
import static com.user.userapi.adapter.in.web.WebTestSupport.activeEmployee;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectBadRequest;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectOnlyFieldError;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.EmployeeOperationForbiddenException;
import com.user.userapi.application.employee.UpdateEmployeeCommand;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.domain.employee.Role;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T16 (spec 003): contrato de {@code PATCH /employees/{id}} (R003-03 CA-01, R003-08, R003-19). Formato inválido é
 * sempre 400, antes do caso de uso (Dúvida 2); 403, 404 e 409 vêm do caso de uso e só são traduzidos aqui.
 */
@WebMvcTest(EmployeeController.class)
@Import(ValidBearerTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class EmployeeControllerPatchTest {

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
        when(departmentQuery.exists(anyString())).thenAnswer(inv -> DEPARTMENTS.contains(inv.<String>getArgument(0)));
    }

    private ResultActions patchJson(String id, String json) throws Exception {
        return mockMvc.perform(patch("/employees/{id}", id).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    // R003-08 CA-01, CA-06: 200 com o registro atualizado; o comando leva só os campos enviados (nome com strip)
    @Test
    void returns200WithUpdatedRecord() throws Exception {
        when(updateEmployeeUseCase.update(any(), eq("123456789"), any())).thenReturn(activeEmployee("123456789",
            "Ana Lima", "ana.souza@itau-unibanco.com.br", "Arquitetura", Role.MANAGER));

        patchJson("123456789", """
            {"name": "  Ana Lima  ", "department": "Arquitetura", "role": "MANAGER"}
            """)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value("123456789"))
            .andExpect(jsonPath("$.name").value("Ana Lima"))
            .andExpect(jsonPath("$.email").value("ana.souza@itau-unibanco.com.br"))
            .andExpect(jsonPath("$.department").value("Arquitetura"))
            .andExpect(jsonPath("$.role").value("MANAGER"))
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.length()").value(6))
            .andExpect(jsonPath("$.temporaryPassword").doesNotExist());

        ArgumentCaptor<UpdateEmployeeCommand> command = ArgumentCaptor.forClass(UpdateEmployeeCommand.class);
        verify(updateEmployeeUseCase).update(eq(WebSecurityTestConfiguration.ADMIN), eq("123456789"),
            command.capture());
        assertThat(command.getValue()).isEqualTo(
            new UpdateEmployeeCommand("Ana Lima", null, "Arquitetura", Role.MANAGER));
    }

    // R003-08 CA-01: um único campo também basta; o e-mail vai sem espaços nas pontas (normalização no serviço)
    @Test
    void singleFieldIsEnough() throws Exception {
        when(updateEmployeeUseCase.update(any(), any(), any())).thenReturn(activeEmployee("123456789", "Ana Souza",
            "ana.lima@itau-unibanco.com.br", "Tecnologia", Role.TEAM_MEMBER));

        patchJson("123456789", "{\"email\": \" Ana.Lima@ITAU-UNIBANCO.COM.BR \"}").andExpect(status().isOk());

        verify(updateEmployeeUseCase).update(any(), eq("123456789"),
            eq(new UpdateEmployeeCommand(null, "Ana.Lima@ITAU-UNIBANCO.COM.BR", null, null)));
    }

    static Stream<Arguments> forbiddenProperties() {
        return Stream.of(
            Arguments.of("id", "\"987654321\""),
            Arguments.of("status", "\"INACTIVE\""),
            Arguments.of("status", "\"ACTIVE\""),
            Arguments.of("version", "3"),
            Arguments.of("password", "\"segredo-ficticio\""),
            Arguments.of("temporaryPassword", "\"segredo-ficticio\""),
            Arguments.of("empty", "true"),
            Arguments.of("createdAt", "\"2026-12-01T12:00:00Z\""));
    }

    // R003-08 CA-05: id, status ou qualquer propriedade desconhecida -> 400 com o nome da propriedade
    @ParameterizedTest(name = "{0}")
    @MethodSource("forbiddenProperties")
    void unknownIdOrStatusFieldReturns400(String property, String jsonValue) throws Exception {
        ResultActions result = patchJson("123456789",
            "{\"name\": \"Ana Lima\", \"" + property + "\": " + jsonValue + "}");

        expectOnlyFieldError(result, property);
        result.andExpect(jsonPath("$.errors[0].message").value("campo não permitido"));
        verifyNoInteractions(updateEmployeeUseCase);
    }

    // R003-08 CA-03: null explícito em qualquer campo -> 400 no campo, mesmo junto de campos válidos
    @ParameterizedTest
    @ValueSource(strings = {"name", "email", "department", "role"})
    void nullFieldReturns400(String field) throws Exception {
        String json = field.equals("name")
            ? "{\"name\": null, \"role\": \"COORD\"}"
            : "{\"name\": \"Ana Lima\", \"" + field + "\": null}";

        ResultActions result = patchJson("123456789", json);

        expectOnlyFieldError(result, field);
        result.andExpect(jsonPath("$.detail").value("Um ou mais campos são inválidos."))
            .andExpect(jsonPath("$.errors[0].message").value("O valor não pode ser nulo."));
        verifyNoInteractions(updateEmployeeUseCase);
    }

    // R003-08 CA-04 (Dúvida 3): {} -> 400 sem errors, com o texto do design
    @Test
    void emptyBodyReturns400() throws Exception {
        ResultActions result = patchJson("123456789", "{}");

        expectBadRequest(result);
        result.andExpect(jsonPath("$.detail")
                .value("Informe ao menos um dos campos: name, email, department ou role."))
            .andExpect(jsonPath("$.errors").doesNotExist());
        verifyNoInteractions(updateEmployeeUseCase);
    }

    // R003-08 CA-05, R001-08 CA-03: JSON malformado ou corpo ausente -> 400 genérico, sem mensagem do parser
    @ParameterizedTest
    @ValueSource(strings = {"{\"name\": ", "{name: 'Ana'}", "not json", "[1, 2]", "\"Ana\"", ""})
    void malformedJsonReturns400(String json) throws Exception {
        ResultActions result = patchJson("123456789", json);

        expectBadRequest(result);
        result.andExpect(jsonPath("$.detail").value("O corpo da requisição está ausente ou não é um JSON válido."))
            .andExpect(jsonPath("$.errors").doesNotExist());
        verifyNoInteractions(updateEmployeeUseCase);
    }

    // R003-08 CA-02, R001-12 CA-02: todos os campos inválidos num único 400; role ADMIN incluso (R003-16 CA-03)
    @Test
    void invalidFieldsListedTogether() throws Exception {
        ResultActions result = patchJson("123456789", """
            {"name": "A", "email": "ana@gmail.com", "department": "tecnologia", "role": "ADMIN"}
            """);

        expectBadRequest(result);
        result.andExpect(jsonPath("$.errors[*].field",
            containsInAnyOrder("name", "email", "department", "role")));
        verifyNoInteractions(updateEmployeeUseCase);
    }

    // R003-08 CA-02: texto presente, mas em branco -> 400 no campo com a mensagem de "obrigatório"
    @Test
    void blankFieldReturns400() throws Exception {
        ResultActions result = patchJson("123456789", "{\"department\": \"   \"}");

        expectOnlyFieldError(result, "department");
        result.andExpect(jsonPath("$.errors[0].message").value("O departamento é obrigatório."));
        verifyNoInteractions(updateEmployeeUseCase);
    }

    // R003-03 CA-01 (Dúvida 2): formato inválido é 400 antes do caso de uso, mesmo que ele fosse responder 404 ou
    // 403 (funcional inexistente, com formato inválido ou fora do alcance)
    @Test
    void validationRunsBeforeUseCase() throws Exception {
        when(updateEmployeeUseCase.update(any(), any(), any())).thenThrow(new EmployeeNotFoundException());

        for (String id : new String[] {"123456789", "abc", "000000000"}) {
            expectOnlyFieldError(patchJson(id, "{\"name\": \"A\"}"), "name");
            expectOnlyFieldError(patchJson(id, "{\"role\": null}"), "role");
            expectOnlyFieldError(patchJson(id, "{\"status\": \"ACTIVE\"}"), "status");
            expectBadRequest(patchJson(id, "{}"));
            expectBadRequest(patchJson(id, "{\"name\": "));
        }
        verifyNoInteractions(updateEmployeeUseCase);

        // Com corpo válido, o 404 do caso de uso aparece normalmente.
        expectProblem(patchJson("abc", "{\"name\": \"Ana Lima\"}"), 404);
    }

    // R003-09, R003-10 CA-01, R003-19 CA-01: a política nega -> 403 genérico em Problem Details
    @Test
    void forbiddenReturns403Problem() throws Exception {
        when(updateEmployeeUseCase.update(any(), any(), any())).thenThrow(new EmployeeOperationForbiddenException());

        ResultActions result = patchJson("123456789", "{\"role\": \"MANAGER\"}");

        expectProblem(result, 403);
        result.andExpect(jsonPath("$.title").value("Acesso negado"))
            .andExpect(jsonPath("$.detail").value("Você não tem permissão para esta operação."))
            .andExpect(jsonPath("$.errors").doesNotExist());
    }

    // R003-08 CA-07, R003-03 CA-05: e-mail já cadastrado e colisão de versão -> 409 em Problem Details
    @Test
    void conflictReturns409() throws Exception {
        when(updateEmployeeUseCase.update(any(), eq("123456789"), any())).thenThrow(new EmailAlreadyInUseException());
        when(updateEmployeeUseCase.update(any(), eq("222222222"), any()))
            .thenThrow(new EmployeeConcurrentUpdateException());

        ResultActions emailInUse = patchJson("123456789", "{\"email\": \"outra.pessoa@itau-unibanco.com.br\"}");
        expectProblem(emailInUse, 409);
        emailInUse.andExpect(jsonPath("$.title").value("Conflito"))
            .andExpect(jsonPath("$.detail").value("E-mail já cadastrado."));

        ResultActions version = patchJson("222222222", "{\"name\": \"Ana Lima\"}");
        expectProblem(version, 409);
        version.andExpect(jsonPath("$.detail").value("O funcionário foi alterado por outra operação. Tente novamente."));
    }

    // Dúvida 2 do design (A): só application/json; outro tipo de mídia -> 415, sem chamar o caso de uso
    @Test
    void nonJsonContentTypeReturns415() throws Exception {
        expectProblem(mockMvc.perform(patch("/employees/{id}", "123456789")
            .contentType(MediaType.TEXT_PLAIN).content("name=Ana")), 415);
        expectProblem(mockMvc.perform(patch("/employees/{id}", "123456789")
            .contentType("application/merge-patch+json").content("{\"name\": \"Ana Lima\"}")), 415);
        verifyNoInteractions(updateEmployeeUseCase);
    }
}
