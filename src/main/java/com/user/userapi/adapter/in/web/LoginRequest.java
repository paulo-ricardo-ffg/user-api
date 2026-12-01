package com.user.userapi.adapter.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * Corpo de {@code POST /auth/login}. Só a presença dos campos é validada: funcional ou senha com formato inválido
 * recebem o 401 uniforme do caso de uso (R002-06 CA-01, CA-04). O {@code toString()} mascara a senha (R002-24 CA-03).
 */
@Schema(description = "Credenciais de login")
public record LoginRequest(

    @Schema(description = "Funcional (9 dígitos)", example = "123456789")
    @NotNull(message = "A funcional é obrigatória.")
    String id,

    @Schema(description = "Senha", format = "password")
    @NotNull(message = "A senha é obrigatória.")
    String password) {

    @Override
    public String toString() {
        return "LoginRequest[id=" + id + ", password=***]";
    }
}
