package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.DEPARTMENTS;
import static com.user.userapi.adapter.in.web.WebTestSupport.activeEmployee;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectBadRequest;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectFieldError;
import static com.user.userapi.adapter.in.web.WebTestSupport.inactiveEmployee;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T18: contrato de {@code GET /employees} (R001-09, R001-10).
 */
@WebMvcTest(EmployeeController.class)
@Import(ValidBearerTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class EmployeeControllerListTest {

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

    private void listReturns(List<Employee> items, long total) {
        when(listEmployeesUseCase.list(any(), any(), any())).thenAnswer(inv -> {
            PageQuery page = inv.getArgument(2);
            return new PageResult<>(items, total, page.page(), page.size());
        });
    }

    // R001-09 CA-01, R001-10 CA-01: array simples, página 0 / tamanho 20 por padrão e cabeçalhos de paginação
    @Test
    void returnsArrayWithDefaultPageAndHeaders() throws Exception {
        listReturns(List.of(
            activeEmployee("123456789", "Ana Souza", "ana.souza@itau-unibanco.com.br", "Tecnologia", Role.TEAM_MEMBER),
            activeEmployee("987654321", "Bruno Lima", "bruno.lima@itau-unibanco.com.br", "E-commerce", Role.MANAGER)),
            2);

        mockMvc.perform(get("/employees"))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$").isArray())
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[0].id").value("123456789"))
            .andExpect(jsonPath("$[0].name").value("Ana Souza"))
            .andExpect(jsonPath("$[0].email").value("ana.souza@itau-unibanco.com.br"))
            .andExpect(jsonPath("$[0].department").value("Tecnologia"))
            .andExpect(jsonPath("$[0].role").value("TEAM_MEMBER"))
            .andExpect(jsonPath("$[0].status").value("ACTIVE"))
            .andExpect(jsonPath("$[0].version").doesNotExist())
            .andExpect(jsonPath("$[0].createdAt").doesNotExist())
            .andExpect(jsonPath("$[1].id").value("987654321"))
            .andExpect(jsonPath("$[1].role").value("MANAGER"))
            .andExpect(header().string("X-Total-Count", "2"))
            .andExpect(header().string("X-Page", "0"))
            .andExpect(header().string("X-Page-Size", "20"))
            .andExpect(header().string("Link", containsString("rel=\"first\"")))
            .andExpect(header().string("Link", containsString("rel=\"last\"")))
            .andExpect(header().string("Link", not(containsString("rel=\"next\""))))
            .andExpect(header().string("Link", not(containsString("rel=\"prev\""))));

        // O ator autenticado (relido pela cadeia de segurança) chega ao caso de uso (design 003)
        verify(listEmployeesUseCase).list(eq(WebSecurityTestConfiguration.ADMIN),
            eq(new EmployeeSearchCriteria(null, null, null, null, EmployeeStatus.ACTIVE)), eq(new PageQuery(0, 20)));
    }

    // R001-09 CA-02
    @Test
    void returnsEmptyArray() throws Exception {
        listReturns(List.of(), 0);

        mockMvc.perform(get("/employees").param("name", "ninguem"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray())
            .andExpect(jsonPath("$", hasSize(0)))
            .andExpect(header().string("X-Total-Count", "0"))
            .andExpect(header().string("X-Page", "0"))
            .andExpect(header().string("X-Page-Size", "20"))
            .andExpect(header().exists("Link"));
    }

    // R001-09 CA-03 a CA-06, R001-10: todos os filtros e a página chegam intactos ao caso de uso
    @Test
    void passesFiltersToUseCase() throws Exception {
        listReturns(List.of(
            inactiveEmployee("123456789", "Ana Souza", "ana.souza@itau-unibanco.com.br", "Tecnologia", Role.COORD)),
            11);

        mockMvc.perform(get("/employees")
                .param("name", "sou")
                .param("email", "ANA")
                .param("department", "Tecnologia")
                .param("role", "COORD")
                .param("status", "INACTIVE")
                .param("page", "2")
                .param("size", "5"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].status").value("INACTIVE"))
            .andExpect(header().string("X-Total-Count", "11"))
            .andExpect(header().string("X-Page", "2"))
            .andExpect(header().string("X-Page-Size", "5"));

        verify(listEmployeesUseCase).list(eq(WebSecurityTestConfiguration.ADMIN),
            eq(new EmployeeSearchCriteria("sou", "ANA", "Tecnologia", Role.COORD, EmployeeStatus.INACTIVE)),
            eq(new PageQuery(2, 5)));
    }

    // R001-10 CA-02: 45 itens, page=1&size=20 -> first/prev/next/last preservando os filtros
    @Test
    void linkHeaderHasAllRelationsAndKeepsFilters() throws Exception {
        listReturns(Collections.nCopies(20,
            activeEmployee("123456789", "Ana Souza", "ana.souza@itau-unibanco.com.br", "Tecnologia", Role.COORD)), 45);

        mockMvc.perform(get("/employees").param("department", "Tecnologia").param("page", "1").param("size", "20"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(20)))
            .andExpect(header().string("X-Total-Count", "45"))
            .andExpect(header().string("Link", containsString("rel=\"first\"")))
            .andExpect(header().string("Link", containsString("rel=\"prev\"")))
            .andExpect(header().string("Link", containsString("rel=\"next\"")))
            .andExpect(header().string("Link", containsString("rel=\"last\"")))
            .andExpect(header().string("Link", containsString("department=Tecnologia")))
            .andExpect(header().string("Link", containsString("page=2")))
            .andExpect(header().string("Link", not(containsString("://"))));
    }

    // R001-10 CA-03: size 100 é o máximo aceito
    @Test
    void acceptsSizeOfOneHundred() throws Exception {
        listReturns(List.of(), 0);

        mockMvc.perform(get("/employees").param("size", "100"))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Page-Size", "100"));
        verify(listEmployeesUseCase).list(any(), any(), eq(new PageQuery(0, 100)));
    }

    // R001-09 CA-07: role, status ou departamento inválido -> 400 com o nome do parâmetro
    @ParameterizedTest
    @MethodSource("invalidFilters")
    void rejectsInvalidRoleStatusOrDepartment(String parameter, String value) throws Exception {
        expectFieldError(mockMvc.perform(get("/employees").param(parameter, value)), parameter);
        verifyNoInteractions(listEmployeesUseCase);
    }

    static Stream<Arguments> invalidFilters() {
        return Stream.of(
            Arguments.of("role", "ADMIN"),
            Arguments.of("role", "coord"),
            Arguments.of("role", "CEO"),
            Arguments.of("status", "active"),
            Arguments.of("status", "DELETED"),
            Arguments.of("department", "tecnologia"),
            Arguments.of("department", "Ecommerce"),
            Arguments.of("department", "Financeiro"),
            // Design: filtros de texto têm tamanho máximo
            Arguments.of("name", "a".repeat(101)),
            Arguments.of("email", "a".repeat(255)));
    }

    // R001-06 CA-04: filtro de departamento com mais de 50 caracteres -> 400 com o nome dele, sem consultar o banco
    @ParameterizedTest
    @ValueSource(ints = {51, 300})
    void rejectsDepartmentFilterLongerThanFiftyWithoutQueryingDatabase(int length) throws Exception {
        expectFieldError(mockMvc.perform(get("/employees").param("department", "T".repeat(length))), "department");
        verifyNoInteractions(departmentQuery);
        verifyNoInteractions(listEmployeesUseCase);
    }

    // R001-09 CA-08: filtro de nome ou e-mail com caractere de controle -> 400 com o nome do parâmetro, nunca 500
    @ParameterizedTest
    @MethodSource("filtersWithControlCharacter")
    void rejectsTextFilterWithControlCharacter(String parameter, String value) throws Exception {
        expectFieldError(mockMvc.perform(get("/employees").param(parameter, value)), parameter);
        verifyNoInteractions(listEmployeesUseCase);
    }

    static Stream<Arguments> filtersWithControlCharacter() {
        return Stream.of(
            Arguments.of("name", "\u0000"),
            Arguments.of("name", "Ana\u0000"),
            Arguments.of("name", "Ana\nSouza"),
            Arguments.of("name", "Ana\tSouza"),
            Arguments.of("email", "\u0000"),
            Arguments.of("email", "ana\u0000@itau"),
            Arguments.of("email", "ana\r\n"));
    }

    // Design, correção 5: o caminho do Link é a rota fixa, nunca a URI bruta. Desde a spec 002 (decisão do usuário
    // em 30/11/2026, opção A), o firewall padrão do Spring Security recusa parâmetros de matriz (";") antes do
    // controller, com 400 em Problem Details; a URI bruta nunca chega à paginação nem à resposta.
    @Test
    void linkUsesFixedPathEvenWithMatrixParameters() throws Exception {
        listReturns(Collections.nCopies(20,
            activeEmployee("123456789", "Ana Souza", "ana.souza@itau-unibanco.com.br", "Tecnologia", Role.COORD)), 45);

        ResultActions rejected = mockMvc.perform(get("/employees;x=y").param("page", "1").param("size", "20"));

        expectBadRequest(rejected);
        rejected.andExpect(header().doesNotExist("Link"))
            .andExpect(content().string(not(containsString(";x"))))
            .andExpect(content().string(not(containsString("x=y"))))
            .andExpect(jsonPath("$.errors").doesNotExist());
        verifyNoInteractions(listEmployeesUseCase);

        // Sem o parâmetro de matriz, a mesma consulta usa a rota fixa no Link (o comportamento original da correção 5).
        mockMvc.perform(get("/employees").param("page", "1").param("size", "20"))
            .andExpect(status().isOk())
            .andExpect(header().string("Link",
                "</employees?page=0&size=20>; rel=\"first\", "
                    + "</employees?page=0&size=20>; rel=\"prev\", "
                    + "</employees?page=2&size=20>; rel=\"next\", "
                    + "</employees?page=2&size=20>; rel=\"last\""));
    }

    // R001-10 CA-06: página muito além da última -> 200 com [] e prev/last na última página real
    @Test
    void hugePageReturnsEmptyArrayWithCoherentLinks() throws Exception {
        listReturns(List.of(), 45);

        mockMvc.perform(get("/employees").param("page", "21474837").param("size", "100"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)))
            .andExpect(header().string("X-Total-Count", "45"))
            .andExpect(header().string("X-Page", "21474837"))
            .andExpect(header().string("Link",
                "</employees?page=0&size=100>; rel=\"first\", "
                    + "</employees?page=0&size=100>; rel=\"prev\", "
                    + "</employees?page=0&size=100>; rel=\"last\""));
        verify(listEmployeesUseCase).list(any(), any(), eq(new PageQuery(21474837, 100)));
    }

    // R001-10 CA-03: size acima de 100, abaixo de 1 ou page negativa -> 400
    @ParameterizedTest
    @MethodSource("invalidPaging")
    void rejectsSizeAbove100BelowOneAndNegativePage(String parameter, String value) throws Exception {
        expectFieldError(mockMvc.perform(get("/employees").param(parameter, value)), parameter);
        verifyNoInteractions(listEmployeesUseCase);
    }

    static Stream<Arguments> invalidPaging() {
        return Stream.of(
            Arguments.of("size", "101"),
            Arguments.of("size", "1000"),
            Arguments.of("size", "0"),
            Arguments.of("size", "-1"),
            Arguments.of("page", "-1"));
    }

    // R001-10 CA-03: valores de paginação não numéricos também são requisição inválida
    @ParameterizedTest
    @ValueSource(strings = {"page", "size"})
    void rejectsNonNumericPaging(String parameter) throws Exception {
        expectBadRequest(mockMvc.perform(get("/employees").param(parameter, "abc")));
        verifyNoInteractions(listEmployeesUseCase);
    }
}
