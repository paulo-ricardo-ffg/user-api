package com.user.userapi.infrastructure;

import com.user.userapi.application.demo.DemoSeedResult;
import com.user.userapi.application.demo.SeededEmployee;
import com.user.userapi.application.demo.port.in.SeedDemoDataUseCase;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;

/**
 * Carga do perfil {@code demo} na subida (R004-08 a R004-11). Só existe com o perfil ativo ({@link DemoConfiguration}).
 *
 * <p>Roda antes do {@link FirstAdminInitializer} ({@link #ORDER} menor): em banco vazio, a carga cria o {@code ADMIN}
 * de demonstração e o primeiro ADMIN não é criado (Dúvida 7). O {@code SpringApplication} ordena os
 * {@link ApplicationRunner} pelo {@link Ordered}.
 *
 * <p>Logs: {@code WARN} de perfil ativo sempre (R004-10 CA-02); {@code WARN} quando a carga é ignorada (R004-09 CA-03);
 * {@code INFO} com funcional, nome, cargo e departamento de cada pessoa e com a funcional do {@code ADMIN}
 * (R004-11 CA-01). Senhas e hashes nunca entram no log (R004-11 CA-02). Uma exceção do caso de uso sai do runner e
 * impede a subida.
 */
public class DemoDataInitializer implements ApplicationRunner, Ordered {

    /** Antes do primeiro ADMIN ({@link FirstAdminInitializer#ORDER}). */
    public static final int ORDER = 0;

    static final String ACTIVE_WARNING = "Perfil demo ATIVO: cria pessoas e credenciais públicas de demonstração. "
        + "Não use em produção.";
    static final String SKIPPED_WARNING = "Carga do perfil demo ignorada: o banco não está vazio.";
    static final String PERSON_MESSAGE = "Demo: funcional {} | {} | {} | {}";
    static final String ADMIN_MESSAGE = "Demo: ADMIN de demonstração, funcional {}";

    private static final Logger LOG = LoggerFactory.getLogger(DemoDataInitializer.class);

    private final SeedDemoDataUseCase seedDemoData;
    private final DemoProperties properties;

    public DemoDataInitializer(SeedDemoDataUseCase seedDemoData, DemoProperties properties) {
        this.seedDemoData = Objects.requireNonNull(seedDemoData, "seedDemoData");
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    @Override
    public void run(ApplicationArguments args) {
        LOG.warn(ACTIVE_WARNING);
        DemoSeedResult result = seedDemoData.seedIfEmpty(properties.toCommand());
        switch (result) {
            case DemoSeedResult.Skipped skipped -> LOG.warn(SKIPPED_WARNING);
            case DemoSeedResult.Seeded seeded -> {
                for (SeededEmployee employee : seeded.employees()) {
                    LOG.info(PERSON_MESSAGE, employee.id().value(), employee.name(), employee.role(),
                        employee.department());
                }
                LOG.info(ADMIN_MESSAGE, seeded.adminId().value());
            }
        }
    }

    @Override
    public int getOrder() {
        return ORDER;
    }
}
