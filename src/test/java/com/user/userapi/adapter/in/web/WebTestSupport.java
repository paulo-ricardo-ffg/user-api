package com.user.userapi.adapter.in.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Fixtures compartilhadas e asserções de Problem Details para os testes de contrato web (R001-12).
 */
final class WebTestSupport {

    static final String EMAIL_DOMAIN = "itau-unibanco.com.br";
    static final String BAD_REQUEST_TITLE = "Requisição inválida";
    static final String GENERIC_500_DETAIL = "Erro interno. Tente novamente mais tarde.";
    static final Set<String> DEPARTMENTS = Set.of("Arquitetura", "E-commerce", "Tecnologia", "Recursos Humanos");
    static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");

    /** Fragmentos que nunca podem chegar ao corpo de uma resposta (R001-12 CA-01). */
    static final List<String> INTERNAL_FRAGMENTS = List.of(
        "Exception", "exception", "trace", "at com.", "at org.", "java.", "org.springframework", "org.hibernate",
        "com.fasterxml", "jackson", "Jackson", "SQL", "select ", "insert into", "PSQL", "Unexpected character",
        "line:", "column:");

    private WebTestSupport() {
    }

    static Employee activeEmployee(String id, String name, String email, String department, Role role) {
        return Employee.register(EmployeeId.of(id), name, Email.of(email, EMAIL_DOMAIN), new Department(department),
            role, NOW);
    }

    static Employee inactiveEmployee(String id, String name, String email, String department, Role role) {
        return Employee.restore(EmployeeId.of(id), name, Email.of(email, EMAIL_DOMAIN), new Department(department),
            role, EmployeeStatus.INACTIVE, NOW, NOW, 1L);
    }

    /** Formato comum de Problem Details: problem+json, status, title e detail (R001-12 CA-01). */
    static void expectProblem(ResultActions result, int httpStatus) throws Exception {
        result.andExpect(status().is(httpStatus))
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.status").value(httpStatus))
            .andExpect(jsonPath("$.title", not(emptyOrNullString())))
            .andExpect(jsonPath("$.detail", not(emptyOrNullString())));
        expectNoInternals(result);
    }

    /** 400 com o título de validação (R001-12 CA-02). */
    static void expectBadRequest(ResultActions result) throws Exception {
        expectProblem(result, 400);
        result.andExpect(jsonPath("$.title").value(BAD_REQUEST_TITLE));
    }

    /** 400 cuja lista {@code errors} contém o campo, cada item com mensagem não vazia. */
    static void expectFieldError(ResultActions result, String field) throws Exception {
        expectBadRequest(result);
        result.andExpect(jsonPath("$.errors[*].field", hasItem(field)))
            .andExpect(jsonPath("$.errors[*].message", everyItem(not(emptyOrNullString()))));
    }

    /** 400 cuja lista {@code errors} cita só o campo informado (os outros campos eram válidos). */
    static void expectOnlyFieldError(ResultActions result, String field) throws Exception {
        expectFieldError(result, field);
        result.andExpect(jsonPath("$.errors[*].field", everyItem(is(field))));
    }

    /** Sem stack trace, nome de classe, SQL ou mensagem de framework (R001-12 CA-01). */
    static void expectNoInternals(ResultActions result) throws Exception {
        for (String fragment : INTERNAL_FRAGMENTS) {
            result.andExpect(content().string(not(containsString(fragment))));
        }
    }
}
