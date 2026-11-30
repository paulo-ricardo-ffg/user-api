package com.user.userapi.support;

import java.time.Instant;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Relógio controlável para os testes ponta a ponta (design 002, "Relógio controlável"; R002-27 CA-02).
 *
 * <p>O {@link MutableClock} é {@code @Primary}: substitui o {@code Clock.systemUTC()} da {@code ClockConfiguration} em
 * todos os pontos de injeção (casos de uso, emissor e validador do JWT, controller). Os testes mudam o horário com
 * {@link MutableClock#setInstant} e {@link MutableClock#advance}, sem {@code sleep}. Usar com {@code @Import}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class MutableClockTestConfiguration {

    /** Instante inicial do relógio: 30/11/2026, 10:00:00 UTC. */
    public static final Instant START = Instant.parse("2026-11-30T10:00:00Z");

    @Bean
    @Primary
    public MutableClock mutableClock() {
        return new MutableClock(START);
    }
}
