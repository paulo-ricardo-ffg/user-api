package com.user.userapi.infrastructure;

import com.user.userapi.application.account.port.in.CreateFirstAdminUseCase;
import com.user.userapi.domain.employee.EmployeeId;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;

/**
 * Cria o primeiro ADMIN na subida da aplicação, se ainda não existir nenhum (R002-21).
 *
 * <p>Quando uma conta é criada, registra a funcional em {@code INFO} (CA-02); a senha nunca é registrada. A exceção
 * do caso de uso (senha inicial ausente ou fora das regras, funcional livre não encontrada) não é tratada aqui: uma
 * exceção lançada por um {@link ApplicationRunner} faz o {@code SpringApplication.run} falhar, e a aplicação não sobe
 * (CA-06).
 *
 * <p>Roda depois da carga do perfil {@code demo} ({@link DemoDataInitializer#ORDER}), para que, em banco vazio com o
 * perfil, o {@code ADMIN} de demonstração já exista e nenhum primeiro ADMIN seja exigido (spec 004, Dúvida 7).
 */
public class FirstAdminInitializer implements ApplicationRunner, Ordered {

    /** Depois de {@link DemoDataInitializer#ORDER}. */
    public static final int ORDER = 100;

    static final String CREATED_MESSAGE =
        "Primeiro ADMIN criado. Funcional: {}. Faça login com a senha inicial e troque a senha.";

    private static final Logger LOG = LoggerFactory.getLogger(FirstAdminInitializer.class);

    private final CreateFirstAdminUseCase createFirstAdmin;
    private final AdminBootstrapProperties properties;

    public FirstAdminInitializer(CreateFirstAdminUseCase createFirstAdmin, AdminBootstrapProperties properties) {
        this.createFirstAdmin = Objects.requireNonNull(createFirstAdmin, "createFirstAdmin");
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    @Override
    public void run(ApplicationArguments args) {
        Optional<EmployeeId> created = createFirstAdmin.createIfAbsent(properties.initialPassword());
        // A funcional não é segredo (design 002, "Dados sensíveis e logs"); a senha nunca entra no log.
        created.ifPresent(id -> LOG.info(CREATED_MESSAGE, id.value()));
    }

    @Override
    public int getOrder() {
        return ORDER;
    }
}
