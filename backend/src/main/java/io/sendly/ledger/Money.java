package io.sendly.ledger;

import java.math.BigDecimal;
import java.util.Objects;

public record Money(Unit currency, long minor) {
    public enum Unit {
        EUR(2),
        JPY(0),
        KWD(3),
        USD(2);
        public final int scale;

        Unit(int scale) {
            this.scale = scale;
        }
    }

    public Money {
        Objects.requireNonNull(currency);
    }

    public static Money parse(Unit unit, String decimal) {
        if (decimal == null
                || decimal.length() > 24
                || !decimal.matches("-?(0|[1-9][0-9]*)([.][0-9]+)?"))
            throw new IllegalArgumentException("Invalid decimal");
        BigDecimal value = new BigDecimal(decimal);
        if (value.scale() > unit.scale) throw new IllegalArgumentException("Excess precision");
        return new Money(unit, value.movePointRight(unit.scale).longValueExact());
    }

    public String format() {
        return BigDecimal.valueOf(minor, currency.scale).toPlainString();
    }

    private long same(Money other) {
        if (other.currency != currency) throw new IllegalArgumentException("Currency mismatch");
        return other.minor;
    }

    public Money plus(Money other) {
        return new Money(currency, Math.addExact(minor, same(other)));
    }

    public Money minus(Money other) {
        return new Money(currency, Math.subtractExact(minor, same(other)));
    }
}
