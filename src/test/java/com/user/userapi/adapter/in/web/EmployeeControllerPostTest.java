package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.DEPARTMENTS;
import static com.user.userapi.adapter.in.web.WebTestSupport.GENERIC_500_DETAIL;
import static com.user.userapi.adapter.in.web.WebTestSupport.activeEmployee;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectBadRequest;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectOnlyFieldError;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeIdGenerationException;
import com.user.userapi.application.employee.EmployeeOperationForbiddenException;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.RegisterEmployeeCommand;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.domain.employee.InvalidEmployeeDataException;
import com.user.userapi.domain.employee.Role;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T17: contrato de {@code POST /employees} (R001-02 CA-04, R001-03 a R001-08, R001-12).
 */
@WebMvcTest(EmployeeController.class)
@Import(ValidBearerTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class EmployeeControllerPostTest {

    private static final String VALID_EMAIL = "ana.souza@itau-unibanco.com.br";
    /** Senha temporária fictícia devolvida pelo caso de uso falso. */
    private static final TemporaryPassword TEMPORARY = new TemporaryPassword("TemporariaFicticia20");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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

    private static Map<String, Object> validBody() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "Ana Souza");
        body.put("email", VALID_EMAIL);
        body.put("department", "Tecnologia");
        body.put("role", "TEAM_MEMBER");
        return body;
    }

    private static Map<String, Object> bodyWith(String field, Object value) {
        Map<String, Object> body = validBody();
        if (value == Absent.VALUE) {
            body.remove(field);
        } else {
            body.put(field, value);
        }
        return body;
    }

    private ResultActions postJson(String json) throws Exception {
        return mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions postBody(Map<String, Object> body) throws Exception {
        return postJson(objectMapper.writeValueAsString(body));
    }

    /** Marcador de "propriedade não enviada". */
    private enum Absent { VALUE }

    private void registerReturnsEmployeeFromCommand(String id) {
        when(registerEmployeeUseCase.register(any(), any())).thenAnswer(inv -> {
            RegisterEmployeeCommand command = inv.getArgument(1);
            return new EmployeeWithTemporaryPassword(
                activeEmployee(id, command.name(), command.email(), command.department(), command.role()), TEMPORARY);
        });
    }

    // R001-08 CA-01, R001-03 CA-03, R001-04 CA-02
    @Test
    void createsAndReturns201WithLocation() throws Exception {
        registerReturnsEmployeeFromCommand("123456789");
        Map<String, Object> body = validBody();
        body.put("name", "  Ana Souza  ");
        body.put("email", " Ana.Souza@ITAU-UNIBANCO.COM.BR ");

        postBody(body)
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", "/employees/123456789"))
            .andExpect(jsonPath("$.id").value("123456789"))
            .andExpect(jsonPath("$.name").value("Ana Souza"))
            .andExpect(jsonPath("$.email").value("ana.souza@itau-unibanco.com.br"))
            .andExpect(jsonPath("$.department").value("Tecnologia"))
            .andExpect(jsonPath("$.role").value("TEAM_MEMBER"))
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.version").doesNotExist())
            .andExpect(jsonPath("$.createdAt").doesNotExist())
            .andExpect(jsonPath("$.updatedAt").doesNotExist());

        ArgumentCaptor<RegisterEmployeeCommand> command = ArgumentCaptor.forClass(RegisterEmployeeCommand.class);
        verify(registerEmployeeUseCase).register(eq(WebSecurityTestConfiguration.ADMIN), command.capture());
        assertThat(command.getValue().name()).isEqualTo("Ana Souza");
        assertThat(command.getValue().email()).isEqualTo("Ana.Souza@ITAU-UNIBANCO.COM.BR");
        assertThat(command.getValue().department()).isEqualTo("Tecnologia");
        assertThat(command.getValue().role()).isEqualTo(Role.TEAM_MEMBER);
    }

    // R001-06 CA-01: cada departamento da lista é aceito e devolvido sem alteração
    @ParameterizedTest
    @ValueSource(strings = {"Arquitetura", "E-commerce", "Tecnologia", "Recursos Humanos"})
    void acceptsEachKnownDepartment(String department) throws Exception {
        registerReturnsEmployeeFromCommand("123456789");

        postBody(bodyWith("department", department))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.department").value(department));
    }

    // R001-07 CA-01: cada role é aceito e devolvido com a mesma grafia
    @ParameterizedTest
    @EnumSource(Role.class)
    void acceptsEachRole(Role role) throws Exception {
        registerReturnsEmployeeFromCommand("123456789");

        postBody(bodyWith("role", role.name()))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.role").value(role.name()));
    }

    // R001-03 CA-02: os limites 2 e 100 (após o strip) são aceitos
    @ParameterizedTest
    @MethodSource("namesOnTheBoundary")
    void acceptsNameWithTwoOrHundredCharacters(String name) throws Exception {
        registerReturnsEmployeeFromCommand("123456789");

        postBody(bodyWith("name", name)).andExpect(status().isCreated());
    }

    static Stream<String> namesOnTheBoundary() {
        return Stream.of("Al", " Al ", "a".repeat(100), "  " + "a".repeat(100) + "  ");
    }

    // R001-02 CA-04: o cliente nunca envia o id
    @Test
    void rejectsIdInBody() throws Exception {
        ResultActions result = postBody(bodyWith("id", "123456789"));

        expectOnlyFieldError(result, "id");
        result.andExpect(jsonPath("$.errors[0].message").value("campo não permitido"));
        verifyNoInteractions(registerEmployeeUseCase);
    }

    // R001-08 CA-02: status e qualquer propriedade desconhecida -> 400 com o nome da propriedade
    @ParameterizedTest
    @MethodSource("forbiddenProperties")
    void rejectsStatusAndUnknownProperty(String property, Object value) throws Exception {
        ResultActions result = postBody(bodyWith(property, value));

        expectOnlyFieldError(result, property);
        result.andExpect(jsonPath("$.errors[0].message").value("campo não permitido"));
        verifyNoInteractions(registerEmployeeUseCase);
    }

    static Stream<Arguments> forbiddenProperties() {
        return Stream.of(
            Arguments.of("status", "INACTIVE"),
            Arguments.of("status", "ACTIVE"),
            Arguments.of("password", "segredo-ficticio"),
            Arguments.of("createdAt", "2026-11-28T12:00:00Z"),
            Arguments.of("version", 3));
    }

    // R001-08 CA-03: JSON malformado -> 400 genérico em Problem Details, sem a mensagem do parser
    @ParameterizedTest
    @ValueSource(strings = {
        "{\"name\": \"Ana Souza\", \"email\": ",
        "{name: 'Ana'}",
        "not json at all",
        "[1, 2, 3]",
        ""})
    void rejectsMalformedJson(String json) throws Exception {
        ResultActions result = postJson(json);

        expectBadRequest(result);
        result.andExpect(jsonPath("$.errors").doesNotExist());
        verifyNoInteractions(registerEmployeeUseCase);
    }

    // R001-08 CA-04, R001-12 CA-02: todos os campos inválidos num único 400
    @Test
    void listsAllFieldErrorsInSingle400() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "A");
        body.put("email", "ana@rh.itau-unibanco.com.br");
        body.put("department", "tecnologia");
        body.put("role", "ADMIN");

        ResultActions result = postBody(body);

        expectBadRequest(result);
        result.andExpect(jsonPath("$.errors[*].field", hasItems("name", "email", "department", "role")));
        verifyNoInteractions(registerEmployeeUseCase);
    }

    // R001-08 CA-04: um objeto vazio informa todos os campos obrigatórios de uma vez
    @Test
    void emptyBodyListsAllRequiredFields() throws Exception {
        ResultActions result = postJson("{}");

        expectBadRequest(result);
        result.andExpect(jsonPath("$.errors[*].field", hasItems("name", "email", "department", "role")));
        verifyNoInteractions(registerEmployeeUseCase);
    }

    // R001-03 CA-01, CA-02
    @ParameterizedTest
    @MethodSource("invalidNames")
    void rejectsInvalidName(Object name) throws Exception {
        ResultActions result = postBody(bodyWith("name", name));

        expectOnlyFieldError(result, "name");
        verifyNoInteractions(registerEmployeeUseCase);
    }

    static Stream<Object> invalidNames() {
        return Stream.of(Absent.VALUE, null, "", "   ", "A", "  A  ", "a".repeat(101), " " + "a".repeat(101) + " ");
    }

    // R001-04 CA-01, CA-03
    @ParameterizedTest
    @MethodSource("invalidEmails")
    void rejectsInvalidEmailSubdomainAndLookalike(Object email) throws Exception {
        ResultActions result = postBody(bodyWith("email", email));

        expectOnlyFieldError(result, "email");
        verifyNoInteractions(registerEmployeeUseCase);
    }

    static Stream<Object> invalidEmails() {
        return Stream.of(
            Absent.VALUE, null, "", "   ",
            "ana", "ana@", "@itau-unibanco.com.br", "ana souza@itau-unibanco.com.br",
            "ana@rh.itau-unibanco.com.br",
            "ana@itau-unibanco.com.br.evil.com",
            "ana@itauunibanco.com.br",
            "ana@gmail.com",
            "a".repeat(64) + "." + "b".repeat(170) + "@itau-unibanco.com.br");
    }

    // R001-06 CA-02
    @ParameterizedTest
    @MethodSource("invalidDepartments")
    void rejectsUnknownOrMisspelledDepartment(Object department) throws Exception {
        ResultActions result = postBody(bodyWith("department", department));

        expectOnlyFieldError(result, "department");
        verifyNoInteractions(registerEmployeeUseCase);
    }

    static Stream<Object> invalidDepartments() {
        return Stream.of(Absent.VALUE, null, "", "   ", "tecnologia", "Ecommerce", "TECNOLOGIA", " Tecnologia",
            "Financeiro");
    }

    // R001-06 CA-04: departamento com mais de 50 caracteres -> 400 no campo, sem consultar o banco
    @ParameterizedTest
    @ValueSource(ints = {51, 300})
    void rejectsDepartmentLongerThanFiftyWithoutQueryingDatabase(int length) throws Exception {
        ResultActions result = postBody(bodyWith("department", "T".repeat(length)));

        expectOnlyFieldError(result, "department");
        verifyNoInteractions(departmentQuery);
        verifyNoInteractions(registerEmployeeUseCase);
    }

    // R001-03 CA-04: nome com caractere de controle (NUL, quebra de linha, tab...) -> 400 em name, nunca 500
    @ParameterizedTest
    @ValueSource(strings = {"Ana\u0000Souza", "Ana\nSouza", "Ana\r\nSouza", "Ana\tSouza", "Ana\u007FSouza"})
    void rejectsNameWithControlCharacter(String name) throws Exception {
        ResultActions result = postBody(bodyWith("name", name));

        expectOnlyFieldError(result, "name");
        verifyNoInteractions(registerEmployeeUseCase);
    }

    // R001-07 CA-02: role ausente, ADMIN, minúsculo ou desconhecido -> erro de campo (não falha de parse)
    @ParameterizedTest
    @MethodSource("invalidRoles")
    void rejectsMissingOrAdminRole(Object role) throws Exception {
        ResultActions result = postBody(bodyWith("role", role));

        expectOnlyFieldError(result, "role");
        verifyNoInteractions(registerEmployeeUseCase);
    }

    static Stream<Object> invalidRoles() {
        return Stream.of(Absent.VALUE, null, "", "   ", "ADMIN", "team_member", "Manager", "CEO");
    }

    // R001-05 CA-01, CA-02
    @Test
    void duplicateEmailReturns409() throws Exception {
        when(registerEmployeeUseCase.register(any(), any())).thenThrow(new EmailAlreadyInUseException());

        expectProblem(postBody(validBody()), 409);
    }

    // R001-02 CA-03: geração de id esgotada -> 500 genérico sem detalhe interno
    @Test
    void idGenerationFailureReturnsGeneric500() throws Exception {
        when(registerEmployeeUseCase.register(any(), any())).thenThrow(new EmployeeIdGenerationException());

        ResultActions result = postBody(validBody());

        expectProblem(result, 500);
        result.andExpect(jsonPath("$.detail").value(GENERIC_500_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist());
    }

    // R001-06 CA-02 (defesa em profundidade): a rejeição do domínio/aplicação também vira erro de campo
    @Test
    void domainValidationErrorBecomesFieldError() throws Exception {
        when(registerEmployeeUseCase.register(any(), any())).thenThrow(
            new InvalidEmployeeDataException("department", "Departamento não permitido."));

        ResultActions result = postBody(validBody());

        expectOnlyFieldError(result, "department");
        result.andExpect(jsonPath("$.errors[0].message").value("Departamento não permitido."));
    }

    // R001-08: só JSON é aceito como corpo
    @Test
    void rejectsNonJsonContentType() throws Exception {
        mockMvc.perform(post("/employees").contentType(MediaType.TEXT_PLAIN).content("Ana Souza"))
            .andExpect(status().is4xxClientError());
        verifyNoInteractions(registerEmployeeUseCase);
    }

    // ---- Spec 003 (T14): senha temporária na resposta (R003-07) e 403 da política (R003-06, R003-19) ----

    // R003-07 CA-01, R003-18 CA-01: 201 com Location, os campos do registro, a senha temporária e no-store
    @Test
    void createdResponseHasTemporaryPasswordAndNoStore() throws Exception {
        registerReturnsEmployeeFromCommand("123456789");

        postBody(validBody())
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", "/employees/123456789"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.id").value("123456789"))
            .andExpect(jsonPath("$.name").value("Ana Souza"))
            .andExpect(jsonPath("$.email").value(VALID_EMAIL))
            .andExpect(jsonPath("$.department").value("Tecnologia"))
            .andExpect(jsonPath("$.role").value("TEAM_MEMBER"))
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.temporaryPassword").value(TEMPORARY.value()))
            .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    // R003-06 CA-01, CA-03, R003-19 CA-01: criação proibida -> 403 em Problem Details, distinto da troca obrigatória
    @Test
    void forbiddenCreationReturns403Problem() throws Exception {
        when(registerEmployeeUseCase.register(any(), any())).thenThrow(new EmployeeOperationForbiddenException());

        ResultActions result = postBody(validBody());

        expectProblem(result, 403);
        result.andExpect(jsonPath("$.title").value("Acesso negado"))
            .andExpect(jsonPath("$.detail").value("Você não tem permissão para esta operação."))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.temporaryPassword").doesNotExist())
            .andExpect(header().doesNotExist("Location"));
    }
}