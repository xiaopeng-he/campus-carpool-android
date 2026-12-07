package com.hexp.campuscarpool.domain;

import com.hexp.campuscarpool.domain.RideSearch.Criteria;
import com.hexp.campuscarpool.domain.RideSearch.Match;
import com.hexp.campuscarpool.domain.TripRecords.Ride;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class RideSearchTest {
    private static final LocalDate DATE = LocalDate.of(2030, 3, 15);
    private static final String ORIGIN = Catalog.CAMPUS_ID;
    private static final String DESTINATION = "west";

    @Test public void returnsCommonWindowAndIncludesTouchingEndpoints() {
        Ride ride = ride(1, ORIGIN, DESTINATION, DATE, "14:00", "15:00", 1, 0);
        assertEquals(Collections.singletonList(new Match(ride, at(DATE, "14:30"), at(DATE, "15:00"))),
                search(ride, "14:30", "15:30", "13:00"));
        assertEquals(Collections.singletonList(new Match(ride, at(DATE, "15:00"), at(DATE, "15:00"))),
                search(ride, "15:00", "16:00", "13:00"));
        assertTrue(search(ride, "16:00", "17:00", "13:00").isEmpty());
    }

    @Test public void excludesOppositeDirectionWrongDateAndInsufficientSeats() {
        Ride matching = ride(1, ORIGIN, DESTINATION, DATE, "14:00", "15:00", 3, 1);
        Ride reverse = ride(2, DESTINATION, ORIGIN, DATE, "14:00", "15:00", 3, 0);
        Ride differentDate = ride(3, ORIGIN, DESTINATION, DATE.plusDays(1), "14:00", "15:00", 3, 0);
        Ride full = ride(4, ORIGIN, DESTINATION, DATE, "14:00", "15:00", 1, 1);
        Ride oneSeat = ride(5, ORIGIN, DESTINATION, DATE, "14:00", "15:00", 2, 1);
        List<Ride> rides = Arrays.asList(reverse, differentDate, full, oneSeat, matching);

        List<Match> matches = RideSearch.match(rides, criteria("14:30", "15:30", 2), at(DATE, "13:00"));
        assertEquals(Collections.singletonList(new Match(matching, at(DATE, "14:30"), at(DATE, "15:00"))),
                matches);
    }

    @Test public void requiresTheCommonEndToBeInTheFuture() {
        Ride ride = ride(1, ORIGIN, DESTINATION, DATE, "14:00", "15:00", 1, 0);
        assertEquals(1, search(ride, "14:00", "14:30", "14:15").size());
        assertTrue(search(ride, "14:00", "14:30", "14:30").isEmpty());
        assertTrue(search(ride, "14:30", "15:30", "15:00").isEmpty());
    }

    @Test public void sortsByCommonStartAndPreservesLegacyPointTimes() {
        Ride fixedTime = new Ride(2, 5, "demo_a", DESTINATION, at(DATE, "14:30"), "东门", 1, 0);
        Ride startsLater = ride(1, ORIGIN, DESTINATION, DATE, "14:50", "15:20", 1, 0);
        List<Match> matches = RideSearch.match(Arrays.asList(startsLater, fixedTime),
                criteria("14:10", "15:00", 1), at(DATE, "13:00"));

        assertEquals(Arrays.asList(
                new Match(fixedTime, at(DATE, "14:30"), at(DATE, "14:30")),
                new Match(startsLater, at(DATE, "14:50"), at(DATE, "15:00"))), matches);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsAnEndBeforeTheStart() {
        criteria("15:30", "14:30", 1);
    }

    private static List<Match> search(Ride ride, String earliest, String latest, String now) {
        return RideSearch.match(Collections.singletonList(ride), criteria(earliest, latest, 1), at(DATE, now));
    }

    private static Criteria criteria(String earliest, String latest, int seats) {
        return new Criteria(ORIGIN, DESTINATION, DATE, LocalTime.parse(earliest), LocalTime.parse(latest), seats);
    }

    private static Ride ride(long id, String origin, String destination, LocalDate date, String earliest,
                             String latest, int capacity, int confirmed) {
        return new Ride(id, 0, "demo_a", origin, destination, at(date, earliest), at(date, latest),
                "东门", capacity, confirmed, RidePreferences.NONE, false, 0, false);
    }

    private static long at(LocalDate date, String time) {
        return TripTime.instant(date.atTime(LocalTime.parse(time)));
    }
}
