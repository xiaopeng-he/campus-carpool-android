package com.hexp.campuscarpool.domain;

import java.util.Locale;

public final class Fare {
    private Fare() {}

    public static int perPerson(int amountCents, boolean shared, int partySize) {
        if (partySize < 1 || partySize > 4 || amountCents < 0) {
            throw new IllegalArgumentException("费用或人数超出范围");
        }
        if (!shared) {
            return amountCents;
        }
        return amountCents / partySize + (amountCents % partySize * 2 >= partySize ? 1 : 0);
    }

    public static String yuan(int cents) {
        return String.format(Locale.ROOT, "¥%d.%02d", cents / 100, cents % 100);
    }
}
