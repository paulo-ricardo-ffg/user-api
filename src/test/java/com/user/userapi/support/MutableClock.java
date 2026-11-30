package com.user.userapi.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Objects;

/**
 * Relógio controlável para testes (design 002, "Relógio controlável"; R002-27 CA-02): os testes avançam o tempo em
 * vez de esperar. Seguro para uso entre threads.
 */
public final class MutableClock extends Clock {

    private volatile Instant instant;
    private final ZoneId zone;

    public MutableClock(Instant instant) {
        this(instant, ZoneOffset.UTC);
    }

    private MutableClock(Instant instant, ZoneId zone) {
        this.instant = Objects.requireNonNull(instant, "instant");
        this.zone = Objects.requireNonNull(zone, "zone");
    }

    public void setInstant(Instant instant) {
        this.instant = Objects.requireNonNull(instant, "instant");
    }

    public synchronized void advance(Duration duration) {
        this.instant = instant.plus(Objects.requireNonNull(duration, "duration"));
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    /** Relógio independente na outra zona, começando no mesmo instante. */
    @Override
    public Clock withZone(ZoneId zone) {
        return new MutableClock(instant, zone);
    }

    @Override
    public Instant instant() {
        return instant;
    }
}
