package com.user.userapi.adapter.in.web;

import com.user.userapi.adapter.in.web.validation.ValidPassword;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * Corpo de {@code POST /auth/change-password} (R002-16). A nova senha é validada pelas regras do R002-18; a senha
 * atual só precisa estar presente. O {@code toString()} mascara as duas (R002-24 CA-03).
 */
@Schema(description = "Troca da própria senha")
public record ChangePasswordRequest(

    @Schema(description = "Senha atual", format = "password")
    @NotNull(message = "A senha atual é obrigatória.")
    String currentPassword,

    @Schema(description = "Nova senha: de 12 a 64 caracteres, até 72 bytes em UTF-8, diferente da atual",
        format = "password")
    @NotNull(message = "A nova senha é obrigatória.")
    @ValidPassword
    String newPassword) {

    @Override
    public String toString() {
        return "ChangePasswordRequest[currentPassword=***, newPassword=***]";
    }
}
