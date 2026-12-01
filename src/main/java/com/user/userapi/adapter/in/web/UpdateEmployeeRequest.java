package com.user.userapi.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.user.userapi.adapter.in.web.validation.CorporateEmail;
import com.user.userapi.adapter.in.web.validation.KnownDepartment;
import com.user.userapi.adapter.in.web.validation.TextPatterns;
import com.user.userapi.domain.employee.Department;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Corpo de {@code PATCH /employees/{id}} (R003-08). Todos os campos são opcionais: o campo ausente não muda.
 *
 * <ul>
 *   <li>Cada campo presente segue as mesmas regras do {@link CreateEmployeeRequest}; presente, mas em branco, é
 *       inválido, com a mesma mensagem de "obrigatório" do cadastro.</li>
 *   <li>{@code null} explícito é recusado pelo Jackson ({@code @JsonSetter(nulls = Nulls.FAIL)}, que lança
 *       {@code InvalidNullException}), e o {@code ApiExceptionHandler} responde 400 no campo.</li>
 *   <li>Qualquer outra propriedade (inclusive {@code id} e {@code status}) é rejeitada pelo
 *       {@code fail-on-unknown-properties} global.</li>
 *   <li>O objeto vazio ({@link #hasNoFields()}) é recusado pelo controller com 400 (Dúvida 3 do requirements).</li>
 * </ul>
 *
 * <p><b>Por que classe, e não record:</b> num record, os campos chegam pelo construtor (criador por propriedades), e
 * o Jackson 2.21 aplica o {@code Nulls.FAIL} também ao campo <i>ausente</i> (o valor de ausência passa pelo mesmo
 * provedor de nulos e falha). Com construtor sem argumentos e setters privados, o setter só é chamado para os
 * campos presentes: o ausente fica {@code null} (não muda) e só o {@code null} explícito falha. Os setters fazem o
 * {@code strip} de {@code name} e {@code email} antes da validação, como o construtor compacto do cadastro;
 * {@code department} fica como veio (comparação exata). Não há setter público: o objeto só muda na leitura do JSON.
 */
@Schema(description = "Campos a alterar (ao menos um); os ausentes ficam como estão e null não é aceito")
public final class UpdateEmployeeRequest {

    @Schema(description = "Nome (2 a 100 caracteres, sem espaços nas pontas)", example = "Ana Souza Lima")
    @JsonProperty("name")
    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = TextPatterns.NOT_BLANK, message = "O nome é obrigatório.")
    @Size(min = 2, max = 100, message = "O nome deve ter entre 2 e 100 caracteres.")
    @Pattern(regexp = TextPatterns.NO_CONTROL_CHARACTERS,
        message = "O nome não pode conter caracteres de controle.")
    private String name;

    @Schema(description = "E-mail do domínio corporativo configurado", example = "ana.lima@itau-unibanco.com.br")
    @JsonProperty("email")
    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = TextPatterns.NOT_BLANK, message = "O e-mail é obrigatório.")
    @Size(max = 254, message = "O e-mail deve ter no máximo 254 caracteres.")
    @Email(message = "O e-mail tem formato inválido.")
    @CorporateEmail
    private String email;

    @Schema(description = "Departamento, exatamente como na lista",
        allowableValues = {"Arquitetura", "E-commerce", "Tecnologia", "Recursos Humanos"}, example = "Arquitetura")
    @JsonProperty("department")
    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = TextPatterns.NOT_BLANK, message = "O departamento é obrigatório.")
    @Size(max = Department.MAX_LENGTH, message = "O departamento deve ter no máximo 50 caracteres.")
    @KnownDepartment
    private String department;

    @Schema(description = "Cargo", allowableValues = {"TEAM_MEMBER", "COORD", "MANAGER"}, example = "COORD")
    @JsonProperty("role")
    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = TextPatterns.NOT_BLANK, message = "O cargo é obrigatório.")
    @Pattern(regexp = "TEAM_MEMBER|COORD|MANAGER", message = "O cargo deve ser TEAM_MEMBER, COORD ou MANAGER.")
    private String role;

    /** Usado pelo Jackson: começa sem nenhum campo; só os presentes no JSON passam pelos setters. */
    @JsonCreator
    private UpdateEmployeeRequest() {
    }

    /** Para testes e uso programático; {@code null} = campo não enviado. */
    public UpdateEmployeeRequest(String name, String email, String department, String role) {
        this.name = strip(name);
        this.email = strip(email);
        this.department = department;
        this.role = role;
    }

    public String name() {
        return name;
    }

    public String email() {
        return email;
    }

    public String department() {
        return department;
    }

    public String role() {
        return role;
    }

    /**
     * Nenhum campo enviado ({@code {}}). O nome não segue o padrão de getter ({@code isX}/{@code getX}) de
     * propósito: assim o Jackson e o springdoc não enxergam uma propriedade {@code empty} no corpo.
     */
    public boolean hasNoFields() {
        return name == null && email == null && department == null && role == null;
    }

    @JsonSetter(value = "name", nulls = Nulls.FAIL)
    private void readName(String value) {
        this.name = strip(value);
    }

    @JsonSetter(value = "email", nulls = Nulls.FAIL)
    private void readEmail(String value) {
        this.email = strip(value);
    }

    @JsonSetter(value = "department", nulls = Nulls.FAIL)
    private void readDepartment(String value) {
        this.department = value;
    }

    @JsonSetter(value = "role", nulls = Nulls.FAIL)
    private void readRole(String value) {
        this.role = value;
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }
}
