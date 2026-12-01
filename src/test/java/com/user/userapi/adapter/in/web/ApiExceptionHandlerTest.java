package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.GENERIC_500_DETAIL;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectBadRequest;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.PageResult;
import java.util.List;
import org.springframework.http.HttpHeaders;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.EmployeeOperationForbiddenException;
import com.user.userapi.domain.employee.EmployeeAlreadyActiveException;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T15: tratamento global de erros com Problem Details e sem detalhe interno (R001-12).
 */
@WebMvcTest(EmployeeController.class)
@Import(ValidBearerTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class ApiExceptionHandlerTest {

    private static final String VALID_BODY = """
        {"name": "Ana Souza", "email": "ana.souza@itau-unibanco.com.br", "department": "Tecnologia", "role": "COORD"}
        """;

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
    void allDepartmentsExist() {
        when(departmentQuery.exists(anyString())).thenReturn(true);
    }

    static Stream<RuntimeException> unexpectedErrors() {
        return Stream.of(
            new IllegalStateException("boom"),
            new RuntimeException("ERROR: syntax error at or near \"select\"; SQL [select * from employees]; "
                + "org.postgresql.util.PSQLException"),
            new DataIntegrityViolationException(
                "could not execute statement [insert into employees (id) values (?)]; constraint [ck_employees_role]"),
            new NullPointerException("Cannot invoke \"com.user.userapi.domain.employee.Employee.id()\""),
            // escapou do laço de novas tentativas: não pode revelar nada (design: "se escapar, 500")
            new EmployeeIdAlreadyExistsException());
    }

    // R001-12 CA-01: qualquer erro inesperado -> 500 genérico, sem SQL, nome de classe ou mensagem interna
    @ParameterizedTest
    @MethodSource("unexpectedErrors")
    void unexpectedErrorReturnsGeneric500WithoutInternals(RuntimeException error) throws Exception {
        when(listEmployeesUseCase.list(any(), any(), any())).thenThrow(error);

        ResultActions result = mockMvc.perform(get("/employees"));

        expectProblem(result, 500);
        result.andExpect(jsonPath("$.detail").value(GENERIC_500_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.trace").doesNotExist())
            .andExpect(jsonPath("$.exception").doesNotExist());
    }

    // R001-12 CA-01: o 500 genérico também vale para o fluxo do POST
    @Test
    void unexpectedErrorOnPostReturnsGeneric500() throws Exception {
        when(registerEmployeeUseCase.register(any(), any())).thenThrow(new IllegalStateException("database is down"));

        ResultActions result = mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON)
            .content(VALID_BODY));

        expectProblem(result, 500);
        result.andExpect(jsonPath("$.detail").value(GENERIC_500_DETAIL));
    }

    // R001-12 CA-01, R001-11 CA-02
    @Test
    void notFoundIsProblemJson() throws Exception {
        doThrow(new EmployeeNotFoundException()).when(deactivateEmployeeUseCase).deactivate(any(), eq("123456789"));

        expectProblem(mockMvc.perform(delete("/employees/{id}", "123456789")), 404);
    }

    // R001-12 CA-01, R001-05 CA-01
    @Test
    void conflictIsProblemJson() throws Exception {
        when(registerEmployeeUseCase.register(any(), any())).thenThrow(new EmailAlreadyInUseException());

        ResultActions result = mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON)
            .content(VALID_BODY));

        expectProblem(result, 409);
        result.andExpect(jsonPath("$.errors").doesNotExist());
    }

    // R001-08 CA-03, R001-12 CA-01: JSON malformado -> 400 genérico sem a mensagem do Jackson
    @Test
    void malformedJsonIsGeneric400() throws Exception {
        ResultActions result = mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\": \"Ana\", \"email\": }"));

        expectBadRequest(result);
        result.andExpect(jsonPath("$.errors").doesNotExist());
    }

    // ---- Spec 003 (T14): 403 da política e 409 de já ativo (R003-19) ----

    /** Textos do 403 de troca obrigatória (cadeia de segurança e refresh), escritos a partir da spec 002. */
    private static final String MUST_CHANGE_FILTER_DETAIL =
        "A troca de senha é obrigatória. Use POST /auth/change-password ou faça logout.";
    private static final String MUST_CHANGE_REFRESH_DETAIL =
        "A troca de senha é obrigatória. Faça login novamente e troque a senha.";

    // R003-19 CA-01: 403 da política em Problem Details, texto genérico e distinto do 403 de troca obrigatória
    @Test
    void policyForbiddenIs403DistinctFromPasswordChange() throws Exception {
        doThrow(new EmployeeOperationForbiddenException()).when(deactivateEmployeeUseCase)
            .deactivate(any(), eq("123456789"));

        ResultActions result = mockMvc.perform(delete("/employees/{id}", "123456789"));

        expectProblem(result, 403);
        result.andExpect(jsonPath("$.title").value("Acesso negado"))
            .andExpect(jsonPath("$.detail").value("Você não tem permissão para esta operação."))
            .andExpect(jsonPath("$.detail").value(not(MUST_CHANGE_FILTER_DETAIL)))
            .andExpect(jsonPath("$.detail").value(not(MUST_CHANGE_REFRESH_DETAIL)))
            .andExpect(jsonPath("$.detail").value(not(containsString("123456789"))))
            .andExpect(jsonPath("$.errors").doesNotExist());
    }

    // ---- Spec 003 (T15): null explícito e PATCH vazio (R003-08 CA-03, CA-04) ----

    // R003-08 CA-03: null explícito em campo do PATCH -> 400 com o campo em errors, sem texto do Jackson
    @Test
    void nullFieldReturns400OnField() throws Exception {
        ResultActions result = mockMvc.perform(patch("/employees/{id}", "123456789")
            .contentType(MediaType.APPLICATION_JSON).content("{\"email\": null}"));

        expectBadRequest(result);
        result.andExpect(jsonPath("$.detail").value("Um ou mais campos são inválidos."))
            .andExpect(jsonPath("$.errors.length()").value(1))
            .andExpect(jsonPath("$.errors[0].field").value("email"))
            .andExpect(jsonPath("$.errors[0].message").value("O valor não pode ser nulo."));
        verifyNoInteractions(updateEmployeeUseCase);
    }

    // R003-08 CA-04 (Dúvida 3): PATCH {} -> 400 sem errors, com o texto do design
    @Test
    void emptyPatchReturns400() throws Exception {
        ResultActions result = mockMvc.perform(patch("/employees/{id}", "123456789")
            .contentType(MediaType.APPLICATION_JSON).content("{}"));

        expectBadRequest(result);
        result.andExpect(jsonPath("$.detail")
                .value("Informe ao menos um dos campos: name, email, department ou role."))
            .andExpect(jsonPath("$.errors").doesNotExist());
        verifyNoInteractions(updateEmployeeUseCase);
    }

    // ---- Spec 005 (T09): 415 e 406 com textos fixos em português (R005-06) ----

    /** Textos escritos a partir do design 005 ("Contratos da API"), não do código. */
    private static final String UNSUPPORTED_MEDIA_TYPE_TITLE = "Tipo de mídia não suportado";
    private static final String UNSUPPORTED_MEDIA_TYPE_DETAIL =
        "O tipo de conteúdo da requisição não é aceito nesta rota.";
    private static final String NOT_ACCEPTABLE_TITLE = "Formato de resposta indisponível";
    private static final String NOT_ACCEPTABLE_DETAIL =
        "Não é possível responder no formato solicitado. Use application/json.";

    // R005-06 CA-01: tipo de conteúdo não aceito -> 415 com título e texto fixos, sem ecoar o tipo enviado
    @Test
    void unsupportedMediaTypeUsesFixedPortugueseText() throws Exception {
        ResultActions result = mockMvc.perform(post("/employees").contentType("application/x-tipo-ficticio")
            .content(VALID_BODY));

        expectProblem(result, 415);
        result.andExpect(jsonPath("$.title").value(UNSUPPORTED_MEDIA_TYPE_TITLE))
            .andExpect(jsonPath("$.detail").value(UNSUPPORTED_MEDIA_TYPE_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(content().string(not(containsString("x-tipo-ficticio"))))
            // O Accept preenchido pelo Spring (tipos do servidor) é mantido.
            .andExpect(header().string(HttpHeaders.ACCEPT, containsString(MediaType.APPLICATION_JSON_VALUE)));
        verifyNoInteractions(registerEmployeeUseCase);
    }

    // R005-06 CA-03: Accept incompatível -> 406 com título e texto fixos, sem ecoar o tipo pedido
    @Test
    void notAcceptableUsesFixedPortugueseText() throws Exception {
        when(listEmployeesUseCase.list(any(), any(), any())).thenReturn(new PageResult<>(List.of(), 0, 0, 20));

        ResultActions result = mockMvc.perform(get("/employees").accept("application/x-formato-ficticio"));

        expectProblem(result, 406);
        result.andExpect(jsonPath("$.title").value(NOT_ACCEPTABLE_TITLE))
            .andExpect(jsonPath("$.detail").value(NOT_ACCEPTABLE_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(content().string(not(containsString("x-formato-ficticio"))));
    }

    // R003-12 CA-03, R003-19 CA-03: registro já ativo -> 409 em Problem Details, sem dados de outros registros
    @Test
    void alreadyActiveIs409() throws Exception {
        when(registerEmployeeUseCase.register(any(), any())).thenThrow(new EmployeeAlreadyActiveException());

        ResultActions result = mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON)
            .content(VALID_BODY));

        expectProblem(result, 409);
        result.andExpect(jsonPath("$.title").value("Conflito"))
            .andExpect(jsonPath("$.detail").value("O funcionário já está ativo."))
            .andExpect(jsonPath("$.errors").doesNotExist());
    }
}