package com.user.userapi.adapter.in.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;

/**
 * Para os testes de contrato da spec 001, que passam a exigir autenticação (design 002, "Impacto na spec 001"): além
 * da cadeia real de {@link WebSecurityTestConfiguration}, toda requisição do {@code MockMvc} leva por padrão um
 * Bearer válido (conta sem troca obrigatória). O token passa por toda a validação real (assinatura, emissor, tempo
 * e conversor). Uma requisição que defina o próprio {@code Authorization} mantém o valor dela.
 *
 * <p>Fica numa classe separada de propósito: o {@code SecurityRulesWebTest} importa só a
 * {@link WebSecurityTestConfiguration}, para poder testar requisições sem token.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import(WebSecurityTestConfiguration.class)
public class ValidBearerTestConfiguration {

    @Bean
    public MockMvcBuilderCustomizer validBearerByDefault() {
        return builder -> builder.defaultRequest(
            get("/").header(HttpHeaders.AUTHORIZATION, WebSecurityTestConfiguration.validBearer()));
    }
}
