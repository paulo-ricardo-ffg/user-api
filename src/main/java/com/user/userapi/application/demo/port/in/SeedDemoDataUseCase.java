package com.user.userapi.application.demo.port.in;

import com.user.userapi.application.demo.DemoSeedCommand;
import com.user.userapi.application.demo.DemoSeedResult;

public interface SeedDemoDataUseCase {

    /**
     * Cria as pessoas, as contas e o {@code ADMIN} de demonstração se o banco não tiver nenhuma conta nem nenhum
     * funcionário (R004-08, R004-09); senão, não muda nada e devolve {@link DemoSeedResult.Skipped}.
     *
     * @throws com.user.userapi.application.demo.DemoConfigurationException configuração inválida ou funcional livre
     *         não encontrada
     */
    DemoSeedResult seedIfEmpty(DemoSeedCommand command);
}
