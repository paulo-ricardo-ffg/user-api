package com.user.userapi.application.demo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Dados da carga do perfil {@code demo} (R004-08): as pessoas e as duas senhas públicas de demonstração (uma para os
 * funcionários, outra para o {@code ADMIN} de demonstração). A lista é copiada e fica imutável; elementos nulos são
 * mantidos para o serviço recusá-los com mensagem clara. O {@code toString()} mascara as senhas (R004-11 CA-02).
 */
public record DemoSeedCommand(List<DemoPerson> people, String employeePassword, String adminPassword) {

    public DemoSeedCommand {
        people = people == null ? null : Collections.unmodifiableList(new ArrayList<>(people));
    }

    @Override
    public String toString() {
        return "DemoSeedCommand[people=" + people + ", employeePassword=***, adminPassword=***]";
    }
}
