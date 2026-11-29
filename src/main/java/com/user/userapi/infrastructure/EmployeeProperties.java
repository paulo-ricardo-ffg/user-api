package com.user.userapi.infrastructure;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings under {@code app.employee}. The corporate e-mail domain is required.
 */
@Validated
@ConfigurationProperties(prefix = "app.employee")
public record EmployeeProperties(@NotBlank String emailDomain) {
}
