package com.hexp.campuscarpool;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import com.hexp.campuscarpool.data.CarpoolStore;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.RideSearch;
import com.hexp.campuscarpool.domain.RuleViolation;
import com.hexp.campuscarpool.domain.TripTime;
import com.hexp.campuscarpool.domain.TripRecords.Status;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

public final class CarpoolManagementTest {
    private static final String DB = "carpool-management-test.db";
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final long departure = TripTime.instant(LocalDate.of(2027, 1, 15).atTime(14, 0));
    private final long latest = departure + 3600000;
    private CarpoolStore store;

    @Before public void start() {
        context.deleteDatabase(DB);
        store = new CarpoolStore(context, DB);
    }
    @After public void end() {
        store.close();
        context.deleteDatabase(DB);
    }
    private CarpoolService as(String user) { return at(user, departure - 86400000); }
    private CarpoolService at(String user, long now) {
        return new CarpoolService(store, user, Clock.fixed(Instant.ofEpochMilli(now), TripTime.ZONE));
    }
    private long ride(int capacity) {
        CarpoolService a = as("demo_a");
        return a.publishRide(a.savePlan("west-transfer", 1, departure), departure, latest, "东门", capacity);
    }
    private void reopen() {
        store.close();
        store = new CarpoolStore(context, DB);
    }

    @Test public void onlyOwnerCanCancelAndApplicationsPersistWithoutSeatChanges() {
        long ride = ride(2);
        long pending = as("demo_b").apply(ride);
        long confirmed = as("c").apply(ride);
        as("demo_a").confirm(confirmed);
        assertThrows(RuleViolation.class, () -> as("demo_b").cancelRide(ride));
        assertFalse(as("demo_a").getRide(ride).cancelled());
        as("demo_a").cancelRide(ride);
        as("demo_a").cancelRide(ride);
        assertTrue(as("demo_b").searchRides(null, null).isEmpty());
        assertEquals(1, as("demo_a").listMyRides().size());
        assertEquals(2, as("demo_a").listRideApplications(ride).size());
        assertEquals(Status.PENDING, store.application(pending).status());
        assertEquals(Status.CONFIRMED, store.application(confirmed).status());
        assertEquals(1, as("demo_a").getRide(ride).remaining());
        assertThrows(RuleViolation.class, () -> as("d").apply(ride));
        assertThrows(RuleViolation.class, () -> as("demo_a").confirm(pending));
        assertThrows(RuleViolation.class, () -> as("demo_a").confirm(confirmed));
        assertThrows(RuleViolation.class, () -> as("demo_b").withdrawApplication(pending));
        reopen();
        var history = as("demo_b").listMyApplications();
        assertEquals(1, history.size());
        assertEquals("已取消", history.get(0).ride().applicationLabel(history.get(0).application()));
        assertTrue(as("demo_b").searchRides(null, null).isEmpty());
        assertEquals(1, as("demo_a").getRide(ride).remaining());
    }

    @Test public void onlyActionableRequestsOnOwnedRidesCountAsPending() {
        long upcoming = ride(2);
        long otherUpcoming = ride(2);
        long cancelled = ride(1);
        long filled = ride(1);
        long remote = as("demo_b").publishRide("fengtai", "west", departure, latest, "西门", 1);
        as("demo_b").apply(upcoming);
        long withdrawing = as("c").apply(upcoming);
        as("demo_b").apply(otherUpcoming);
        as("demo_b").apply(cancelled);
        long accepted = as("demo_b").apply(filled);
        as("c").apply(filled);
        as("demo_a").apply(remote);

        as("c").withdrawApplication(withdrawing);
        as("demo_a").cancelRide(cancelled);
        as("demo_a").confirm(accepted);
        reopen();

        assertEquals(java.util.Map.of(upcoming, 1, otherUpcoming, 1), as("demo_a").pendingApplicationsForMyRides());
        assertEquals(java.util.Map.of(remote, 1), as("demo_b").pendingApplicationsForMyRides());
        assertTrue(at("demo_a", latest).pendingApplicationsForMyRides().isEmpty());
    }

    @Test public void updatesFollowRecipientAndCancellationSupersedesConfirmation() {
        long ride = ride(1);
        long b = as("demo_b").apply(ride);
        as("c").apply(ride);
        assertTrue(as("demo_b").applicationUpdates().isEmpty());
        as("demo_a").confirm(b);
        var result = as("demo_b").applicationUpdates().get(0);
        assertEquals(ride, result.application().rideId());
        assertEquals(Status.CONFIRMED, result.application().status());
        assertFalse(result.cancelled());
        assertEquals(Status.NOT_SELECTED, as("c").applicationUpdates().get(0).application().status());
        assertTrue(as("outsider").applicationUpdates().isEmpty());
        assertTrue(as("demo_a").applicationUpdates().isEmpty());
        as("demo_a").cancelRide(ride);
        reopen();
        assertEquals(1, as("demo_b").applicationUpdates().size());
        assertTrue(as("demo_b").applicationUpdates().get(0).cancelled());
        assertTrue(at("demo_b", latest).applicationUpdates().isEmpty());
    }

    @Test public void withdrawalAlertsOnlyHostAndCancelledPendingAlertsOnlyApplicant() {
        long first = ride(2);
        long second = ride(1);
        as("demo_b").withdrawApplication(as("demo_b").apply(first));
        as("demo_b").apply(second);
        as("demo_a").cancelRide(second);
        var host = as("demo_a").applicationUpdates();
        assertEquals(1, host.size());
        assertEquals(Status.WITHDRAWN, host.get(0).application().status());
        assertEquals(first, host.get(0).application().rideId());
        var applicant = as("demo_b").applicationUpdates();
        assertEquals(1, applicant.size());
        assertEquals(second, applicant.get(0).application().rideId());
        assertTrue(applicant.get(0).cancelled());
    }

    @Test public void cancellationDeadlineIsLatestNotEarliestAndEqualityIsRejected() {
        long first = ride(1);
        assertEquals(first, at("demo_b", departure + 1).searchRides(null, null).get(0).id());
        at("demo_a", latest - 1).cancelRide(first);
        long second = ride(1);
        assertThrows(RuleViolation.class, () -> at("demo_a", latest).cancelRide(second));
        assertThrows(RuleViolation.class, () -> at("demo_a", latest + 1).cancelRide(second));
        assertFalse(as("demo_a").getRide(second).cancelled());
        assertTrue(at("demo_b", latest).searchRides(null, null).isEmpty());
    }

    @Test public void pendingWithdrawalIsOwnedIdempotentAndNeverConsumesSeats() {
        long ride = ride(2);
        long other = as("c").apply(ride);
        long application = as("demo_b").apply(ride);
        assertNotEquals(ride, application); // Catch accidentally passing ride ID as application ID.
        assertThrows(RuleViolation.class, () -> as("demo_a").withdrawApplication(application));
        assertThrows(RuleViolation.class, () -> as("c").withdrawApplication(application));
        as("demo_b").withdrawApplication(application);
        as("demo_b").withdrawApplication(application);
        assertEquals(Status.WITHDRAWN, store.application(application).status());
        assertEquals(Status.PENDING, store.application(other).status());
        assertEquals(2, as("demo_a").getRide(ride).remaining());
        assertThrows(RuleViolation.class, () -> as("demo_a").confirm(application));
        assertThrows(RuleViolation.class, () -> as("demo_b").apply(ride));
        reopen();
        var history = as("demo_b").listMyApplications().get(0);
        assertEquals("已撤回", history.ride().applicationLabel(history.application()));
        assertEquals(2, history.ride().remaining());
        assertEquals(Status.WITHDRAWN, as("demo_a").listRideApplications(ride).get(1).status());
    }

    @Test public void confirmedAndNotSelectedCannotWithdrawButExpiredPendingCan() {
        long full = ride(1);
        long confirmed = as("demo_b").apply(full);
        long notSelected = as("c").apply(full);
        as("demo_a").confirm(confirmed);
        assertThrows(RuleViolation.class, () -> as("demo_b").withdrawApplication(confirmed));
        assertThrows(RuleViolation.class, () -> as("c").withdrawApplication(notSelected));
        assertEquals(0, as("demo_a").getRide(full).remaining());
        long expired = ride(1);
        long pending = as("demo_b").apply(expired);
        at("demo_b", latest + 1).withdrawApplication(pending);
        assertEquals(Status.WITHDRAWN, store.application(pending).status());
        assertEquals(1, as("demo_a").getRide(expired).remaining());
    }

    @Test public void lastSeatConfirmationDoesNotOverwriteWithdrawnStatus() {
        long ride = ride(1);
        long withdrawn = as("demo_b").apply(ride);
        long selected = as("c").apply(ride);
        as("demo_b").withdrawApplication(withdrawn);
        as("demo_a").confirm(selected);
        assertEquals(Status.WITHDRAWN, store.application(withdrawn).status());
        assertEquals(0, as("demo_a").getRide(ride).remaining());
    }

    @Test public void concurrentConfirmAndWithdrawHaveOneAtomicWinner() throws Exception {
        long ride = ride(1);
        long application = as("demo_b").apply(ride);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> confirm = pool.submit(() -> {
                start.await();
                try { as("demo_a").confirm(application); return true; }
                catch (RuleViolation expected) { return false; }
            });
            Future<Boolean> withdraw = pool.submit(() -> {
                start.await();
                try { as("demo_b").withdrawApplication(application); return true; }
                catch (RuleViolation expected) { return false; }
            });
            start.countDown();
            assertNotEquals(confirm.get(10, TimeUnit.SECONDS), withdraw.get(10, TimeUnit.SECONDS));
            Status status = store.application(application).status();
            assertTrue(status == Status.WITHDRAWN || status == Status.CONFIRMED);
            assertEquals(status == Status.CONFIRMED ? 0 : 1, as("demo_a").getRide(ride).remaining());
        } finally { pool.shutdownNow(); }
    }

    @Test public void realVersionOneUpgradePreservesIdsForeignKeysAndAllOldStatuses() {
        seedVersionOne();
        store = new CarpoolStore(context, DB);
        assertEquals(8, store.getReadableDatabase().getVersion());
        assertEquals(71, as("demo_a").getMyPlan(41).rideId());
        assertEquals("旧费用", as("demo_a").getMyPlan(41).quoteDetails());
        assertEquals(departure, as("demo_a").getRide(71).latestDepartureAt());
        assertFalse(as("demo_a").getRide(71).cancelled());
        assertEquals(3, as("demo_a").listRideApplications(71).size());
        assertEquals(Status.CONFIRMED, store.application(92).status());
        assertEquals(Status.NOT_SELECTED, store.application(93).status());
        as("demo_b").withdrawApplication(91);
        as("demo_a").cancelRide(71);
        try (Cursor check = store.getReadableDatabase().rawQuery("PRAGMA foreign_key_check", null)) {
            assertFalse(check.moveToFirst());
        }
        reopen();
        assertEquals(Status.WITHDRAWN, store.application(91).status());
        assertEquals(1, as("demo_a").getRide(71).remaining());
        assertTrue(as("demo_a").getRide(71).cancelled());
        assertEquals("已取消", as("demo_b").listMyApplications().get(0).ride().label(departure - 1));
    }

    private void seedVersionOne() {
        store.close();
        try (SQLiteDatabase db = context.openOrCreateDatabase(DB, 0, null)) {
            db.execSQL("CREATE TABLE plans (id INTEGER PRIMARY KEY,user_id TEXT NOT NULL,place_id TEXT NOT NULL,"
                    + "route_id TEXT NOT NULL,route_name TEXT NOT NULL,party_size INTEGER NOT NULL CHECK(party_size BETWEEN 1 AND 4),"
                    + "departure_at INTEGER NOT NULL,duration_min INTEGER NOT NULL,quote_cents INTEGER NOT NULL,quote_details TEXT NOT NULL)");
            db.execSQL("CREATE TABLE rides (id INTEGER PRIMARY KEY,plan_id INTEGER NOT NULL UNIQUE REFERENCES plans(id),"
                    + "departure_at INTEGER NOT NULL,meeting_point TEXT NOT NULL,capacity INTEGER NOT NULL CHECK(capacity BETWEEN 1 AND 3))");
            db.execSQL("CREATE TABLE applications (id INTEGER PRIMARY KEY,ride_id INTEGER NOT NULL REFERENCES rides(id),"
                    + "applicant_id TEXT NOT NULL,created_at INTEGER NOT NULL,status TEXT NOT NULL "
                    + "CHECK(status IN ('PENDING','CONFIRMED','NOT_SELECTED')),UNIQUE(ride_id,applicant_id))");
            db.execSQL("CREATE INDEX plans_user_idx ON plans(user_id)");
            db.execSQL("CREATE INDEX rides_departure_idx ON rides(departure_at)");
            db.execSQL("CREATE INDEX applications_applicant_idx ON applications(applicant_id)");
            db.execSQL("INSERT INTO plans VALUES (41,'demo_a','west','west-transfer','旧路线',1,?,60,1600,'旧费用')", new Object[]{departure});
            db.execSQL("INSERT INTO rides VALUES (71,41,?,'旧集合点',2)", new Object[]{departure});
            db.execSQL("INSERT INTO applications VALUES (91,71,'demo_b',?,'PENDING')", new Object[]{departure - 1});
            db.execSQL("INSERT INTO applications VALUES (92,71,'c',?,'CONFIRMED')", new Object[]{departure - 1});
            db.execSQL("INSERT INTO applications VALUES (93,71,'d',?,'NOT_SELECTED')", new Object[]{departure - 1});
            db.setVersion(1);
        }
    }


    @Test public void managementVersionTwoUpgradePreservesCancelledRidesAndWithdrawnApplications() {
        seedVersionOne();
        try (SQLiteDatabase db = context.openOrCreateDatabase(DB, 0, null)) {
            db.execSQL("ALTER TABLE rides ADD COLUMN latest_departure_at INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE rides ADD COLUMN cancelled INTEGER NOT NULL DEFAULT 0 CHECK (cancelled IN (0,1))");
            db.execSQL("UPDATE rides SET latest_departure_at = ?, cancelled = 1 WHERE id = 71", new Object[]{latest});
            db.execSQL("ALTER TABLE applications RENAME TO applications_v1");
            db.execSQL("CREATE TABLE applications (id INTEGER PRIMARY KEY,ride_id INTEGER NOT NULL REFERENCES rides(id),"
                    + "applicant_id TEXT NOT NULL,created_at INTEGER NOT NULL,status TEXT NOT NULL "
                    + "CHECK(status IN ('PENDING','CONFIRMED','NOT_SELECTED','WITHDRAWN')),UNIQUE(ride_id,applicant_id))");
            db.execSQL("INSERT INTO applications SELECT * FROM applications_v1");
            db.execSQL("DROP TABLE applications_v1");
            db.execSQL("CREATE INDEX applications_applicant_idx ON applications(applicant_id)");
            db.execSQL("UPDATE applications SET status = 'WITHDRAWN' WHERE id = 91");
            db.setVersion(2);
        }
        store = new CarpoolStore(context, DB);
        var ride = as("demo_a").getRide(71);
        assertEquals(8, store.getReadableDatabase().getVersion());
        assertEquals(Catalog.CAMPUS_ID, ride.originId());
        assertEquals(latest, ride.latestDepartureAt());
        assertTrue(ride.cancelled());
        assertEquals(Status.WITHDRAWN, store.application(91).status());
        assertTrue(as("demo_b").searchRides(null, null).isEmpty());
        try (Cursor check = store.getReadableDatabase().rawQuery("PRAGMA foreign_key_check", null)) {
            assertFalse(check.moveToFirst());
        }
    }

    @Test public void publishingVersionFiveUpgradeKeepsDirectRidesWithoutPlans() {
        seedVersionOne();
        try (SQLiteDatabase db = context.openOrCreateDatabase(DB, 0, null)) {
            db.execSQL("DROP TABLE applications");
            db.execSQL("DROP TABLE rides");
            db.execSQL("CREATE TABLE rides (id INTEGER PRIMARY KEY,plan_id INTEGER UNIQUE REFERENCES plans(id),"
                    + "owner_id TEXT NOT NULL,origin_id TEXT NOT NULL,place_id TEXT NOT NULL,departure_at INTEGER NOT NULL,"
                    + "latest_departure_at INTEGER NOT NULL,meeting_point TEXT NOT NULL,capacity INTEGER NOT NULL,"
                    + "window_preference TEXT NOT NULL,air_preference TEXT NOT NULL,luggage_preference TEXT NOT NULL,"
                    + "ride_note TEXT NOT NULL,is_demo INTEGER NOT NULL,group_size INTEGER NOT NULL)");
            db.execSQL("CREATE TABLE applications (id INTEGER PRIMARY KEY,ride_id INTEGER NOT NULL REFERENCES rides(id),"
                    + "applicant_id TEXT NOT NULL,created_at INTEGER NOT NULL,status TEXT NOT NULL "
                    + "CHECK(status IN ('PENDING','CONFIRMED','NOT_SELECTED')),UNIQUE(ride_id,applicant_id))");
            db.execSQL("CREATE INDEX rides_departure_idx ON rides(departure_at)");
            db.execSQL("CREATE INDEX applications_applicant_idx ON applications(applicant_id)");
            db.execSQL("INSERT INTO rides VALUES (72,NULL,'demo_a','west','fengtai',?,?,'返程集合点',2,"
                    + "'DISCUSS','DISCUSS','DISCUSS','保留备注',0,1)", new Object[]{departure, latest});
            db.execSQL("INSERT INTO applications VALUES (94,72,'demo_b',?,'PENDING')", new Object[]{departure - 1});
            db.setVersion(5);
        }
        store = new CarpoolStore(context, DB);
        var ride = as("demo_a").getRide(72);
        assertEquals(8, store.getReadableDatabase().getVersion());
        assertEquals(0, ride.planId());
        assertEquals("west", ride.originId());
        assertEquals("保留备注", ride.preferences().note());
        assertEquals(1, ride.groupSize());
        assertFalse(ride.cancelled());
        as("demo_b").withdrawApplication(94);
        assertEquals(Status.WITHDRAWN, store.application(94).status());
        try (Cursor check = store.getReadableDatabase().rawQuery("PRAGMA foreign_key_check", null)) {
            assertFalse(check.moveToFirst());
        }
    }

    @Test public void directPublishingMatchingAndManagementUseTheSameRide() {
        var a = as("demo_a");
        var b = as("demo_b");
        long rideId = a.publishRide(Catalog.CAMPUS_ID, "west", departure, latest, "东门", 1);
        var date = TripTime.local(departure).toLocalDate();
        var criteria = new RideSearch.Criteria(Catalog.CAMPUS_ID, "west", date,
                LocalTime.of(14, 30), LocalTime.of(15, 30), 1);
        var matches = b.searchMatchingRides(criteria);
        assertEquals(1, matches.size());
        assertEquals(rideId, matches.get(0).ride().id());
        assertEquals(departure + 1800000, matches.get(0).earliest());
        assertEquals(latest, matches.get(0).latest());
        long applicationId = b.apply(rideId);
        b.withdrawApplication(applicationId);
        assertEquals(1, a.getRide(rideId).remaining());
        assertThrows(RuleViolation.class, () -> a.confirm(applicationId));
        a.cancelRide(rideId);
        assertTrue(b.searchMatchingRides(criteria).isEmpty());
        reopen();
        assertEquals(Status.WITHDRAWN, store.application(applicationId).status());
        assertTrue(as("demo_a").getRide(rideId).cancelled());

        long valid = as("demo_a").publishRide(Catalog.CAMPUS_ID, "west", departure, latest, "北门", 1);
        long confirmed = as("demo_b").apply(valid);
        as("demo_a").confirm(confirmed);
        assertEquals(Status.CONFIRMED, store.application(confirmed).status());
        assertEquals(0, as("demo_a").getRide(valid).remaining());
        assertTrue(as("demo_b").searchMatchingRides(criteria).isEmpty());
    }
}
