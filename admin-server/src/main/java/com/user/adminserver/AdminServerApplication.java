package com.user.adminserver;

import de.codecentric.boot.admin.server.config.EnableAdminServer;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Servidor do Spring Boot Admin que monitora a user-api (spec 006, R006-06 a R006-08).
 *
 * <p>A API é registrada de forma estática pelo {@code SimpleDiscoveryClient} do Spring Cloud (Dúvida 1 = B):
 * a API não conhece o Admin. O painel tem login próprio por formulário ({@link AdminSecurityConfiguration}).
 */
@SpringBootApplication
@EnableAdminServer
@ConfigurationPropertiesScan
public class AdminServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(AdminServerApplication.class, args);
    }
}
