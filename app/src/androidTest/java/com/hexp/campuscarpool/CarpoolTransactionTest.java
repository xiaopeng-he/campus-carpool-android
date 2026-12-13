package com.hexp.campuscarpool;

import android.content.Context;

import androidx.test.platform.app.InstrumentationRegistry;

import com.hexp.campuscarpool.data.CarpoolStore;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.RidePreferences;
import com.hexp.campuscarpool.domain.RuleViolation;
import com.hexp.campuscarpool.domain.TripTime;
import com.hexp.campuscarpool.domain.TripRecords.Status;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.time.Clock;
import java.time.LocalDate;

import static org.junit.Assert.*;

public final class CarpoolTransactionTest {
    private static final String DB = "carpool-transaction-test.db";
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final LocalDate departureDate = LocalDate.of(2027, 1, 15);
    private final long departure = TripTime.instant(departureDate.atTime(14, 0));
    private final Clock clock = Clock.fixed(departureDate.minusDays(1).atStartOfDay(TripTime.ZONE).toInstant(),
            TripTime.ZONE);
    private CarpoolStore store;

    @Before public void start() {
        context.deleteDatabase(DB);
        store = new CarpoolStore(context, DB);
    }

    @After public void end() {
        store.close();
        context.deleteDatabase(DB);
    }

    @Test public void planOwnershipFiltersAndConfirmedStateSurviveDatabaseReopen() {
        CarpoolService a = as("demo_a");
        CarpoolService b = as("demo_b");
        long plan = a.savePlan("west-transfer", 3, departure);
        assertEquals(1600, a.getMyPlan(plan).quoteCents());
        assertTrue(b.listMyPlans().isEmpty());
        assertThrows(RuleViolation.class, () -> b.getMyPlan(plan));
        assertThrows(RuleViolation.class, () -> b.publishRide(plan, departure, "校门", 1));
        long ride = a.publishRide(plan, departure, "六里桥地铁站约定上车点", 1);
        assertEquals("liuliqiao", a.getRide(ride).originId());
        assertEquals("west", a.getRide(ride).placeId());
        assertThrows(RuleViolation.class, () -> a.publishRide(plan, departure, "校门", 1));
        assertEquals(ride, b.searchRides("west", departureDate).get(0).id());
        assertTrue(b.searchRides("west", departureDate.plusDays(1)).isEmpty());
        assertTrue(b.searchRides("garden", departureDate).isEmpty());
        assertThrows(RuleViolation.class, () -> a.apply(ride));

        long application = b.apply(ride);
        assertEquals(1, a.getRide(ride).remaining());
        assertEquals(Status.PENDING, b.getMyApplication(ride).status());
        assertThrows(RuleViolation.class, () -> b.apply(ride));
        assertThrows(RuleViolation.class, () -> b.confirm(application));
        a.confirm(application);
        a.confirm(application);
        store.close();
        store = new CarpoolStore(context, DB);
        assertEquals(0, as("demo_a").getRide(ride).remaining());
        assertEquals(Status.CONFIRMED, as("demo_b").getMyApplication(ride).status());
        assertEquals(plan, as("demo_a").listMyPlans().get(0).id());
    }

    @Test public void confirmingLastSeatClosesOtherPendingApplications() {
        CarpoolService a = as("demo_a");
        CarpoolService b = as("demo_b");
        CarpoolService c = as("test_user_c");
        long ride = a.publishRide(a.savePlan("west-transfer", 1, departure), departure, "校门", 1);
        long first = b.apply(ride);
        long second = c.apply(ride);
        a.confirm(first);
        assertEquals(Status.NOT_SELECTED, c.getMyApplication(ride).status());
        assertEquals(0, a.getRide(ride).remaining());
        assertThrows(RuleViolation.class, () -> a.confirm(second));
        assertThrows(RuleViolation.class, () -> as("test_user_d").apply(ride));
    }

    @Test public void directPublishAppearsInLobbyAndMyRidesAfterReopen() {
        CarpoolService owner = as("demo_a");
        long latest = TripTime.instant(departureDate.atTime(15, 0));
        assertThrows(RuleViolation.class, () ->
                owner.publishRide("fengtai", "west", departure, departure - 1, "东门", 1));
        assertTrue(owner.listMyRides().isEmpty());
        RidePreferences preferences = new RidePreferences(RidePreferences.Window.OPEN,
                RidePreferences.Air.OFF, RidePreferences.Luggage.SUITCASE, "  赶火车  ");
        long id = owner.publishRide("fengtai", "west", departure, latest, "  丰台校区东门  ", 1, preferences);
        assertTrue(owner.listMyPlans().isEmpty());

        store.close();
        store = new CarpoolStore(context, DB);
        var ride = as("demo_b").searchRides("west", departureDate).get(0);
        assertEquals(id, ride.id());
        assertEquals(0L, ride.planId());
        assertEquals("demo_a", ride.ownerId());
        assertEquals("fengtai", ride.originId());
        assertEquals("west", ride.placeId());
        assertEquals(departure, ride.departureAt());
        assertEquals(latest, ride.latestDepartureAt());
        assertEquals("丰台校区东门", ride.meetingPoint());
        assertEquals(1, ride.remaining());
        assertEquals(preferences, ride.preferences());
        assertEquals("赶火车", ride.preferences().note());
        assertEquals(ride, as("demo_a").listMyRides().get(0));
    }

    @Test public void expiredRideIsHiddenAndCannotReceiveOrConfirmApplications() {
        CarpoolService a = as("demo_a");
        long ride = a.publishRide(a.savePlan("west-transfer", 1, departure), departure, "校门", 2);
        long pending = as("demo_b").apply(ride);
        Clock later = Clock.fixed(java.time.Instant.ofEpochMilli(departure), TripTime.ZONE);
        CarpoolService expiredOwner = new CarpoolService(store, "demo_a", later);
        CarpoolService expiredApplicant = new CarpoolService(store, "test_user_c", later);
        assertTrue(expiredApplicant.searchRides(null, null).isEmpty());
        assertEquals(ride, expiredOwner.listMyRides().get(0).id());
        assertThrows(RuleViolation.class, () -> expiredApplicant.apply(ride));
        assertThrows(RuleViolation.class, () -> expiredOwner.confirm(pending));
    }

    @Test public void practiceRideCanBeRequestedAndConfirmed() {
        CarpoolService a = as("demo_a");
        CarpoolService b = as("demo_b");
        a.ensurePracticeRide();
        a.ensurePracticeRide();
        var rides = a.searchRides(null, null);
        assertEquals(1, rides.size());
        var ride = rides.get(0);
        assertTrue(ride.demo());
        assertEquals("demo_b", ride.ownerId());
        long application = a.apply(ride.id());
        assertEquals(Status.PENDING, a.getMyApplication(ride.id()).status());
        assertThrows(RuleViolation.class, () -> a.apply(ride.id()));
        b.confirm(application);
        assertEquals(Status.CONFIRMED, a.listMyApplications().get(0).application().status());
        assertEquals(1, a.getRide(ride.id()).remaining());
    }

    @Test public void oneTravelerCanReserveTwoSeatsForLuggage() {
        CarpoolService owner = as("demo_a");
        long id = owner.publishGroupRide("fengtai", "west", departure, departure, "东门",
                1, 2, RidePreferences.NONE);
        var ride = owner.getRide(id);
        assertEquals(1, ride.groupSize());
        assertEquals(2, ride.occupiedSeats());
        assertEquals(2, ride.remaining());
        assertThrows(RuleViolation.class, () -> owner.publishGroupRide("fengtai", "west", departure,
                departure, "东门", 2, 1, RidePreferences.NONE));
    }

    private CarpoolService as(String id) {
        return new CarpoolService(store, id, clock);
    }
}
