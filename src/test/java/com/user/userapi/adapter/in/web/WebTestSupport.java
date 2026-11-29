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
 * Shared fixtures and Problem Details assertions for the web contract tests (R001-12).
 */
final class WebTestSupport {

    static final String EMAIL_DOMAIN = "itau-unibanco.com.br";
    static final String BAD_REQUEST_TITLE = "Requisição inválida";
    static final String GENERIC_500_DETAIL = "Erro interno. Tente novamente mais tarde.";
    static final Set<String> DEPARTMENTS = Set.of("Arquitetura", "E-commerce", "Tecnologia", "Recursos Humanos");
    static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");

    /** Fragments that must never reach a response body (R001-12 CA-01). */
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

    /** Common Problem Details shape: problem+json, status, title and detail (R001-12 CA-01). */
    static void expectProblem(ResultActions result, int httpStatus) throws Exception {
        result.andExpect(status().is(httpStatus))
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.status").value(httpStatus))
            .andExpect(jsonPath("$.title", not(emptyOrNullString())))
            .andExpect(jsonPath("$.detail", not(emptyOrNullString())));
        expectNoInternals(result);
    }

    /** 400 with the validation title (R001-12 CA-02). */
    static void expectBadRequest(ResultActions result) throws Exception {
        expectProblem(result, 400);
        result.andExpect(jsonPath("$.title").value(BAD_REQUEST_TITLE));
    }

    /** 400 whose {@code errors} list contains the field, each entry with a non-empty message. */
    static void expectFieldError(ResultActions result, String field) throws Exception {
        expectBadRequest(result);
        result.andExpect(jsonPath("$.errors[*].field", hasItem(field)))
            .andExpect(jsonPath("$.errors[*].message", everyItem(not(emptyOrNullString()))));
    }

    /** 400 whose {@code errors} list mentions only the given field (the other fields were valid). */
    static void expectOnlyFieldError(ResultActions result, String field) throws Exception {
        expectFieldError(result, field);
        result.andExpect(jsonPath("$.errors[*].field", everyItem(is(field))));
    }

    /** No stack trace, class name, SQL or framework message (R001-12 CA-01). */
    static void expectNoInternals(ResultActions result) throws Exception {
        for (String fragment : INTERNAL_FRAGMENTS) {
            result.andExpect(content().string(not(containsString(fragment))));
        }
    }
}
