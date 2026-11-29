package com.user.userapi.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import com.user.userapi.domain.employee.EmployeeId;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.mockito.quality.Strictness;

class SecureRandomEmployeeIdGeneratorTest {

    private static final long LOWER = 100_000_000L;
    private static final long UPPER = 999_999_999L;

    // R001-02 CA-01: sampling with the real SecureRandom always yields 9 digits within range
    @Test
    void generatesNineDigitsInRange() {
        SecureRandomEmployeeIdGenerator generator = new SecureRandomEmployeeIdGenerator();

        for (int i = 0; i < 10_000; i++) {
            EmployeeId id = generator.next();

            assertThat(id.value()).matches("^[1-9][0-9]{8}$");
            assertThat(Long.parseLong(id.value())).isBetween(LOWER, UPPER);
        }
    }

    // R001-02 CA-01: the extremes of the random source map exactly to 100000000 and 999999999.
    // The mocked RandomGenerator answers every bounded method with its smallest (or largest) allowed value,
    // so the test does not depend on which bounded method the implementation chooses.
    @Test
    void coversLowerAndUpperBounds() {
        SecureRandomEmployeeIdGenerator lowest = new SecureRandomEmployeeIdGenerator(randomAt(Extreme.LOWEST));
        SecureRandomEmployeeIdGenerator highest = new SecureRandomEmployeeIdGenerator(randomAt(Extreme.HIGHEST));

        assertThat(lowest.next().value()).isEqualTo("100000000");
        assertThat(highest.next().value()).isEqualTo("999999999");
    }

    private enum Extreme { LOWEST, HIGHEST }

    private static RandomGenerator randomAt(Extreme extreme) {
        // lenient: only the bounded method actually used by the implementation will be called
        RandomGenerator random = mock(RandomGenerator.class, withSettings().strictness(Strictness.LENIENT));
        boolean low = extreme == Extreme.LOWEST;
        when(random.nextInt(anyInt(), anyInt())).thenAnswer(inv ->
            low ? (int) inv.getArgument(0) : (int) inv.getArgument(1) - 1);
        when(random.nextInt(anyInt())).thenAnswer(inv ->
            low ? 0 : (int) inv.getArgument(0) - 1);
        when(random.nextLong(anyLong(), anyLong())).thenAnswer(inv ->
            low ? (long) inv.getArgument(0) : (long) inv.getArgument(1) - 1);
        when(random.nextLong(anyLong())).thenAnswer(inv ->
            low ? 0L : (long) inv.getArgument(0) - 1);
        return random;
    }
}
