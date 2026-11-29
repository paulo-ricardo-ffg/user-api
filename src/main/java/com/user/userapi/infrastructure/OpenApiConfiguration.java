package com.user.userapi.infrastructure;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Metadados do documento OpenAPI (springdoc). Caminhos padrão: {@code /v3/api-docs} e {@code /swagger-ui.html}.
 */
@Configuration
public class OpenApiConfiguration {

    static final String DESCRIPTION = """
        API REST interna para gestão de colaboradores (banco fictício, apenas dados fictícios).

        **ATENÇÃO: esta versão não tem segurança.** Não há autenticação nem autorização: qualquer cliente \
        pode listar (inclusive inativos, com status=INACTIVE), cadastrar e desativar funcionários. \
        Autenticação e permissões entram em uma versão futura.

        Todos os erros seguem Problem Details (application/problem+json). Erros de validação trazem a \
        propriedade errors, com a lista de campos e mensagens.""";

    @Bean
    public OpenAPI userApiOpenApi() {
        return new OpenAPI().info(new Info()
            .title("user-api: gestão de colaboradores")
            .version("v1")
            .description(DESCRIPTION));
    }
}
