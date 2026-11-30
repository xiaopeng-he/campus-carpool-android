package com.hexp.campuscarpool.domain;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class FareTest {
    @Test
    public void publicFareStaysFixedAndTaxiIsShared() {
        assertEquals(3600, Fare.perPerson(600, false, 1) + Fare.perPerson(3000, true, 1));
        assertEquals(1600, Fare.perPerson(600, false, 3) + Fare.perPerson(3000, true, 3));
        assertEquals(600, Fare.perPerson(600, false, 3));
    }

    @Test
    public void eachSegmentRoundsToTheNearestCent() {
        assertEquals(1000, Fare.perPerson(3001, true, 3));
        assertEquals(1001, Fare.perPerson(3002, true, 3));
        assertEquals(1, Fare.perPerson(2, true, 4));
    }

    @Test
    public void groupSizeMustBeBetweenOneAndFour() {
        assertThrows(IllegalArgumentException.class, () -> Fare.perPerson(3000, true, 0));
        assertThrows(IllegalArgumentException.class, () -> Fare.perPerson(3000, true, 5));
    }
}
