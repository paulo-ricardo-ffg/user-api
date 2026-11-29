package com.user.userapi.infrastructure;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configurações em {@code app.employee}. O domínio corporativo de e-mail é obrigatório.
 */
@Validated
@ConfigurationProperties(prefix = "app.employee")
public record EmployeeProperties(@NotBlank String emailDomain) {
}
