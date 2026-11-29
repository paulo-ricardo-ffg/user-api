package com.user.userapi.infrastructure;

import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.domain.employee.EmployeeId;
import java.security.SecureRandom;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Sorteia um id de 9 dígitos com distribuição uniforme no intervalo 100000000-999999999.
 */
public class SecureRandomEmployeeIdGenerator implements EmployeeIdGenerator {

    private static final int LOWEST_ID = 100_000_000;
    private static final int UPPER_BOUND_EXCLUSIVE = 1_000_000_000;

    private final RandomGenerator random;

    public SecureRandomEmployeeIdGenerator() {
        this(new SecureRandom());
    }

    public SecureRandomEmployeeIdGenerator(RandomGenerator random) {
        this.random = Objects.requireNonNull(random, "random");
    }

    @Override
    public EmployeeId next() {
        int value = random.nextInt(LOWEST_ID, UPPER_BOUND_EXCLUSIVE);
        return EmployeeId.of(Integer.toString(value));
    }
}
