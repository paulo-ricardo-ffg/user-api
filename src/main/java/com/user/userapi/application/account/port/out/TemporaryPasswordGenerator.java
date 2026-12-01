package com.user.userapi.application.account.port.out;

import com.user.userapi.application.account.TemporaryPassword;

/** Gera a senha temporária aleatória e forte de um funcionário (R003-07 CA-02), com gerador criptográfico. */
public interface TemporaryPasswordGenerator {

    TemporaryPassword generate();
}
