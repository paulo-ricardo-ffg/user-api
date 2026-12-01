package com.user.userapi.adapter.in.web;

import com.user.userapi.adapter.in.web.validation.CorporateEmail;
import com.user.userapi.adapter.in.web.validation.KnownDepartment;
import com.user.userapi.adapter.in.web.validation.TextPatterns;
import com.user.userapi.domain.employee.Department;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Corpo de {@code POST /employees}. Qualquer outra propriedade (inclusive {@code id} e {@code status}) é
 * rejeitada pelo Jackson ({@code spring.jackson.deserialization.fail-on-unknown-properties}).
 *
 * <p>O construtor compacto remove os espaços das pontas de {@code name} e {@code email} antes da validação,
 * para que as verificações de tamanho e formato vejam o valor normalizado. {@code department} fica como veio
 * (comparação exata). {@code role} é {@code String} para que um valor inválido vire erro de campo junto com os
 * demais.
 */
@Schema(description = "Dados para cadastrar um funcionário")
public record CreateEmployeeRequest(

    @Schema(description = "Nome (2 a 100 caracteres, sem espaços nas pontas)", example = "Ana Souza")
    @NotBlank(message = "O nome é obrigatório.")
    @Size(min = 2, max = 100, message = "O nome deve ter entre 2 e 100 caracteres.")
    @Pattern(regexp = TextPatterns.NO_CONTROL_CHARACTERS,
        message = "O nome não pode conter caracteres de controle.")
    String name,

    @Schema(description = "E-mail do domínio corporativo configurado", example = "ana.souza@itau-unibanco.com.br")
    @NotBlank(message = "O e-mail é obrigatório.")
    @Size(max = 254, message = "O e-mail deve ter no máximo 254 caracteres.")
    @Email(message = "O e-mail tem formato inválido.")
    @CorporateEmail
    String email,

    @Schema(description = "Departamento, exatamente como na lista",
        allowableValues = {"Arquitetura", "E-commerce", "Tecnologia", "Recursos Humanos"}, example = "Tecnologia")
    @NotBlank(message = "O departamento é obrigatório.")
    @Size(max = Department.MAX_LENGTH, message = "O departamento deve ter no máximo 50 caracteres.")
    @KnownDepartment
    String department,

    @Schema(description = "Cargo", allowableValues = {"TEAM_MEMBER", "COORD", "MANAGER"}, example = "TEAM_MEMBER")
    @NotBlank(message = "O cargo é obrigatório.")
    @Pattern(regexp = "TEAM_MEMBER|COORD|MANAGER", message = "O cargo deve ser TEAM_MEMBER, COORD ou MANAGER.")
    String role) {

    public CreateEmployeeRequest {
        name = strip(name);
        email = strip(email);
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }
}
