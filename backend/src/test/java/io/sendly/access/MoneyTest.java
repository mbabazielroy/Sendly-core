package io.sendly.access;

import static io.sendly.ledger.Money.Unit.*;

import static org.assertj.core.api.Assertions.*;

import io.sendly.ledger.Money;

import org.junit.jupiter.api.Test;

import java.util.Random;

class MoneyTest {
    @Test
    void properties() {
        long seed = Long.getLong("ledger.seed", 780301);
        Random random = new Random(seed);
        for (var unit : Money.Unit.values())
            for (int i = 0; i < 2000; i++) {
                Money a = new Money(unit, random.nextLong() / 2),
                        b = new Money(unit, random.nextLong() / 2);
                assertThat(a.plus(b).minus(b)).as("seed %s step %s", seed, i).isEqualTo(a);
                assertThat(Money.parse(unit, a.format()))
                        .as("seed %s step %s", seed, i)
                        .isEqualTo(a);
            }
    }

    @Test
    void rejectsRoundingAndOverflow() {
        assertThat(new Money(KWD, 1).format()).isEqualTo("0.001");
        assertThat(Money.parse(USD, "90071992547409.93").minor()).isEqualTo(9007199254740993L);
        for (String invalid : new String[] {"1.111", "1e3", "+3", " 4", "01"})
            assertThatIllegalArgumentException().isThrownBy(() -> Money.parse(EUR, invalid));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Money(JPY, 1).plus(new Money(USD, 1)));
        assertThatExceptionOfType(ArithmeticException.class)
                .isThrownBy(() -> new Money(USD, Long.MAX_VALUE).plus(new Money(USD, 1)));
        assertThatExceptionOfType(ArithmeticException.class)
                .isThrownBy(() -> new Money(USD, Long.MIN_VALUE).minus(new Money(USD, 1)));
    }
}
