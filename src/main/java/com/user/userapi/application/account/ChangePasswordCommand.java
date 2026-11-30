package com.user.userapi.application.account;

/** Senha atual e nova senha da troca (R002-16). O {@code toString()} mascara as duas (R002-24 CA-03). */
public record ChangePasswordCommand(String currentPassword, String newPassword) {

    @Override
    public String toString() {
        return "ChangePasswordCommand[currentPassword=***, newPassword=***]";
    }
}
