package com.user.adminserver;

import static org.assertj.core.api.Assertions.assertThat;

import de.codecentric.boot.admin.server.config.AdminServerMarkerConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

/**
 * O contexto do Admin sobe com credenciais fictícias (spec 006, T10; R006-06 CA-02).
 *
 * <p>Também prova que o verificador de compatibilidade do Spring Cloud, que fica ligado, aceita o Boot 3.5.16.
 */
@SpringBootTest(properties = {
    TestCredentials.PANEL_USERNAME_PROPERTY,
    TestCredentials.PANEL_PASSWORD_PROPERTY,
    TestCredentials.TECHNICAL_USERNAME_PROPERTY,
    TestCredentials.TECHNICAL_PASSWORD_PROPERTY,
    TestCredentials.UNREACHABLE_API_PROPERTY
})
class AdminServerApplicationTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void contextLoads() {
        assertThat(context.getBeansOfType(AdminServerMarkerConfiguration.Marker.class)).hasSize(1);
        assertThat(context.getEnvironment().getProperty("spring.cloud.compatibility-verifier.enabled", "true"))
            .isEqualTo("true");
    }
}
