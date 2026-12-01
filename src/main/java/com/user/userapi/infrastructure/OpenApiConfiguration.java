package com.user.userapi.infrastructure;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Metadados do documento OpenAPI (springdoc). Caminhos padrão: {@code /v3/api-docs} e {@code /swagger-ui.html}.
 *
 * <p>O esquema {@value #BEARER_SCHEME} (HTTP, {@code bearer}, formato JWT) é exigido por padrão em todas as
 * operações, espelhando a negação por padrão da cadeia do Spring Security; as rotas públicas ({@code POST
 * /auth/login} e {@code POST /auth/refresh}) anulam o requisito com {@code @SecurityRequirements} vazio no próprio
 * controller (R002-22, R002-26 CA-01).
 */
@Configuration
public class OpenApiConfiguration {

    /** Nome do esquema de segurança no documento. */
    static final String BEARER_SCHEME = "bearerAuth";

    static final String DESCRIPTION = """
        API REST interna para gestão de colaboradores (banco fictício, apenas dados fictícios).

        **Autenticação:** faça login em POST /auth/login com a funcional e a senha; use o accessToken recebido \
        no cabeçalho Authorization: Bearer <token> (botão Authorize do Swagger UI). O access token vale até \
        15 minutos; renove-o em POST /auth/refresh com o refreshToken (de uso único) enquanto a sessão de \
        4 horas estiver ativa. POST /auth/logout encerra a sessão atual. Login e refresh são as únicas rotas \
        públicas da API.

        **Autorização:** o que cada pessoa pode consultar e gerenciar depende do cargo e do departamento \
        atuais de quem chama (TEAM_MEMBER, COORD, MANAGER ou ADMIN), relidos a cada requisição. Registro que \
        você não pode consultar responde 404, igual a um inexistente; operação proibida sobre registro \
        visível responde 403. A senha temporária (cadastro, reativação e redefinição) aparece uma única vez, \
        na resposta de sucesso, e deve ser trocada no primeiro acesso.

        Todos os erros seguem Problem Details (application/problem+json). Erros de validação trazem a \
        propriedade errors, com a lista de campos e mensagens.""";

    @Bean
    public OpenAPI userApiOpenApi() {
        return new OpenAPI()
            .info(new Info()
                .title("user-api: gestão de colaboradores")
                .version("v1")
                .description(DESCRIPTION))
            .components(new Components().addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT")
                .description("Access token JWT obtido em POST /auth/login ou POST /auth/refresh")))
            .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }
}
