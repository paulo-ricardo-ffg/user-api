package com.user.userapi.adapter.in.web;

import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Funcionário com a senha temporária, no formato plano (Dúvida 1 do design 003): os campos de
 * {@link EmployeeResponse} mais {@code temporaryPassword}. Usado só nas respostas de sucesso do cadastro, da
 * reativação e da redefinição de senha, sempre com {@code Cache-Control: no-store} (R003-07, R003-18).
 * O {@code toString()} mascara a senha (R003-18 CA-03).
 */
@Schema(description = "Funcionário com a senha temporária, mostrada uma única vez")
public record EmployeeWithTemporaryPasswordResponse(
    @Schema(description = "Funcional (9 dígitos)", example = "123456789") String id,
    @Schema(example = "Ana Souza") String name,
    @Schema(example = "ana.souza@itau-unibanco.com.br") String email,
    @Schema(example = "Tecnologia") String department,
    Role role,
    EmployeeStatus status,
    @Schema(description = "Senha temporária, mostrada só nesta resposta; a troca é obrigatória no primeiro acesso",
        example = "SenhaFicticiaExemplo1") String temporaryPassword) {

    static EmployeeWithTemporaryPasswordResponse from(EmployeeWithTemporaryPassword result) {
        Employee employee = result.employee();
        return new EmployeeWithTemporaryPasswordResponse(
            employee.id().value(),
            employee.name(),
            employee.email().value(),
            employee.department().name(),
            employee.role(),
            employee.status(),
            result.temporaryPassword().value());
    }

    @Override
    public String toString() {
        return "EmployeeWithTemporaryPasswordResponse[id=" + id + ", status=" + status + ", temporaryPassword=***]";
    }
}
