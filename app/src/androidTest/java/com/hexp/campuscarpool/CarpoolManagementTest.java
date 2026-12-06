package com.hexp.campuscarpool;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import com.hexp.campuscarpool.data.CarpoolStore;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.RuleViolation;
import com.hexp.campuscarpool.domain.TripTime;
import com.hexp.campuscarpool.domain.TripRecords.Status;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
        store = new CarpoolStore(context, DB);
        assertEquals(2, store.getReadableDatabase().getVersion());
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
}
