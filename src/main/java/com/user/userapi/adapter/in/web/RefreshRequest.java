package com.user.userapi.adapter.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Corpo de {@code POST /auth/refresh}. O {@code toString()} mascara o token (R002-24 CA-03). */
@Schema(description = "Refresh token recebido no login ou no refresh anterior")
public record RefreshRequest(

    @Schema(description = "Refresh token opaco")
    @NotNull(message = "O refresh token é obrigatório.")
    String refreshToken) {

    @Override
    public String toString() {
        return "RefreshRequest[refreshToken=***]";
    }
}
