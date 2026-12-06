package com.hexp.campuscarpool.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.hexp.campuscarpool.domain.TripRecords.Application;
import com.hexp.campuscarpool.domain.TripRecords.Plan;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripRecords.Status;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class CarpoolStore extends SQLiteOpenHelper {
    private static final String PLAN_QUERY = "SELECT p.*, COALESCE(r.id,0) AS ride_id FROM plans p "
            + "LEFT JOIN rides r ON r.plan_id = p.id";
    private static final String RIDE_QUERY = "SELECT r.*, p.user_id AS owner_id, p.place_id, "
            + "(SELECT COUNT(*) FROM applications a WHERE a.ride_id = r.id "
            + "AND a.status = 'CONFIRMED') AS confirmed FROM rides r JOIN plans p ON p.id = r.plan_id";

    public CarpoolStore(Context context, String name) {
        super(context.getApplicationContext(), name, null, 2);
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE plans (id INTEGER PRIMARY KEY, user_id TEXT NOT NULL, "
                + "place_id TEXT NOT NULL, route_id TEXT NOT NULL, route_name TEXT NOT NULL, "
                + "party_size INTEGER NOT NULL CHECK (party_size BETWEEN 1 AND 4), "
                + "departure_at INTEGER NOT NULL, duration_min INTEGER NOT NULL, "
                + "quote_cents INTEGER NOT NULL, quote_details TEXT NOT NULL)");
        db.execSQL("CREATE TABLE rides (id INTEGER PRIMARY KEY, plan_id INTEGER NOT NULL UNIQUE "
                + "REFERENCES plans(id), departure_at INTEGER NOT NULL, meeting_point TEXT NOT NULL, "
                + "capacity INTEGER NOT NULL CHECK (capacity BETWEEN 1 AND 3), "
                + "latest_departure_at INTEGER NOT NULL DEFAULT 0, "
                + "cancelled INTEGER NOT NULL DEFAULT 0 CHECK (cancelled IN (0,1)))");
        createApplications(db, "applications");
        db.execSQL("CREATE INDEX plans_user_idx ON plans(user_id)");
        db.execSQL("CREATE INDEX rides_departure_idx ON rides(departure_at)");
        db.execSQL("CREATE INDEX applications_applicant_idx ON applications(applicant_id)");
    }

    private static void createApplications(SQLiteDatabase db, String table) {
        // Only internal, fixed table names are passed here; never user input.
        db.execSQL("CREATE TABLE " + table + " (id INTEGER PRIMARY KEY, ride_id INTEGER NOT NULL "
                + "REFERENCES rides(id), applicant_id TEXT NOT NULL, created_at INTEGER NOT NULL, "
                + "status TEXT NOT NULL CHECK (status IN ('PENDING','CONFIRMED','NOT_SELECTED','WITHDRAWN')), "
                + "UNIQUE (ride_id, applicant_id))");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion != 1 || newVersion != 2) {
            throw new IllegalStateException("Unsupported schema upgrade: " + oldVersion + " → " + newVersion);
        }
        // SQLiteOpenHelper wraps this entire upgrade in one transaction.
        db.execSQL("ALTER TABLE rides ADD COLUMN latest_departure_at INTEGER NOT NULL DEFAULT 0");
        db.execSQL("UPDATE rides SET latest_departure_at = departure_at");
        db.execSQL("ALTER TABLE rides ADD COLUMN cancelled INTEGER NOT NULL DEFAULT 0 CHECK (cancelled IN (0,1))");
        createApplications(db, "applications_v2");
        db.execSQL("INSERT INTO applications_v2 (id,ride_id,applicant_id,created_at,status) "
                + "SELECT id,ride_id,applicant_id,created_at,status FROM applications");
        db.execSQL("DROP TABLE applications");
        db.execSQL("ALTER TABLE applications_v2 RENAME TO applications");
        db.execSQL("CREATE INDEX applications_applicant_idx ON applications(applicant_id)");
    }

    public <T> T transaction(Supplier<T> operation) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            T result = operation.get();
            db.setTransactionSuccessful();
            return result;
        } finally {
            db.endTransaction();
        }
    }

    public long insertPlan(Plan plan) {
        ContentValues values = new ContentValues();
        values.put("user_id", plan.userId());
        values.put("place_id", plan.placeId());
        values.put("route_id", plan.routeId());
        values.put("route_name", plan.routeName());
        values.put("party_size", plan.partySize());
        values.put("departure_at", plan.departureAt());
        values.put("duration_min", plan.durationMinutes());
        values.put("quote_cents", plan.quoteCents());
        values.put("quote_details", plan.quoteDetails());
        return getWritableDatabase().insertOrThrow("plans", null, values);
    }

    public Plan planForUser(long id, String userId) {
        try (Cursor row = getReadableDatabase().rawQuery(
                PLAN_QUERY + " WHERE p.id = ? AND p.user_id = ?", new String[]{number(id), userId})) {
            return row.moveToFirst() ? readPlan(row) : null;
        }
    }

    public List<Plan> plansForUser(String userId) {
        List<Plan> result = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(
                PLAN_QUERY + " WHERE p.user_id = ? ORDER BY p.id DESC", new String[]{userId})) {
            while (rows.moveToNext()) result.add(readPlan(rows));
        }
        return result;
    }

    public long insertRide(long planId, long departureAt, String meetingPoint, int capacity) {
        return insertRide(planId, departureAt, departureAt, meetingPoint, capacity);
    }

    public long insertRide(long planId, long departureAt, long latestDepartureAt,
                           String meetingPoint, int capacity) {
        ContentValues values = new ContentValues();
        values.put("plan_id", planId);
        values.put("departure_at", departureAt);
        values.put("latest_departure_at", latestDepartureAt);
        values.put("meeting_point", meetingPoint);
        values.put("capacity", capacity);
        return getWritableDatabase().insertOrThrow("rides", null, values);
    }

    public Ride ride(long id) {
        try (Cursor row = getReadableDatabase().rawQuery(
                RIDE_QUERY + " WHERE r.id = ?", new String[]{number(id)})) {
            return row.moveToFirst() ? readRide(row) : null;
        }
    }

    public List<Ride> upcomingRides(long now, String placeId, Long start, Long end) {
        StringBuilder filter = new StringBuilder(" WHERE r.cancelled = 0 AND r.latest_departure_at > ?");
        List<String> args = new ArrayList<>();
        args.add(number(now));
        if (placeId != null) {
            filter.append(" AND p.place_id = ?");
            args.add(placeId);
        }
        if (start != null && end != null) {
            filter.append(" AND r.departure_at >= ? AND r.departure_at < ?");
            args.add(number(start));
            args.add(number(end));
        }
        return rides(RIDE_QUERY + filter + " ORDER BY r.departure_at, r.id", args.toArray(new String[0]));
    }

    public List<Ride> ridesForOwner(String userId) {
        return rides(RIDE_QUERY + " WHERE p.user_id = ? ORDER BY r.departure_at, r.id",
                new String[]{userId});
    }

    private List<Ride> rides(String query, String[] args) {
        List<Ride> result = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(query, args)) {
            while (rows.moveToNext()) result.add(readRide(rows));
        }
        return result;
    }

    public long insertApplication(long rideId, String userId, long now) {
        ContentValues values = new ContentValues();
        values.put("ride_id", rideId);
        values.put("applicant_id", userId);
        values.put("created_at", now);
        values.put("status", Status.PENDING.name());
        return getWritableDatabase().insertOrThrow("applications", null, values);
    }

    public Application application(long id) {
        return firstApplication("id = ?", new String[]{number(id)});
    }

    public Application applicationForUser(long rideId, String userId) {
        return firstApplication("ride_id = ? AND applicant_id = ?", new String[]{number(rideId), userId});
    }

    private Application firstApplication(String where, String[] args) {
        try (Cursor row = getReadableDatabase().query("applications", null, where, args, null, null, null)) {
            return row.moveToFirst() ? readApplication(row) : null;
        }
    }

    public List<Application> applicationsForRide(long rideId) {
        return applications("ride_id = ?", new String[]{number(rideId)}, "created_at, id");
    }

    public List<Application> applicationsForUser(String userId) {
        return applications("applicant_id = ?", new String[]{userId}, "created_at DESC, id DESC");
    }

    private List<Application> applications(String where, String[] args, String order) {
        List<Application> result = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().query("applications", null, where, args, null, null, order)) {
            while (rows.moveToNext()) result.add(readApplication(rows));
        }
        return result;
    }

    public void confirmApplication(long id) {
        updatePending("id = ?", number(id), Status.CONFIRMED);
    }

    public void closePendingApplications(long rideId) {
        updatePending("ride_id = ?", number(rideId), Status.NOT_SELECTED);
    }

    public void cancelRide(long rideId) {
        ContentValues changes = new ContentValues();
        changes.put("cancelled", 1);
        getWritableDatabase().update("rides", changes, "id = ? AND cancelled = 0",
                new String[]{number(rideId)});
    }

    public void withdrawApplication(long applicationId) {
        updatePending("id = ?", number(applicationId), Status.WITHDRAWN);
    }

    private void updatePending(String match, String value, Status status) {
        ContentValues changes = new ContentValues();
        changes.put("status", status.name());
        getWritableDatabase().update("applications", changes, match + " AND status = ?",
                new String[]{value, Status.PENDING.name()});
    }

    private static Plan readPlan(Cursor row) {
        return new Plan(integer(row, "id"), string(row, "user_id"), string(row, "place_id"),
                string(row, "route_id"), string(row, "route_name"), (int) integer(row, "party_size"),
                integer(row, "departure_at"), (int) integer(row, "duration_min"),
                (int) integer(row, "quote_cents"), string(row, "quote_details"), integer(row, "ride_id"));
    }

    private static Ride readRide(Cursor row) {
        return new Ride(integer(row, "id"), integer(row, "plan_id"), string(row, "owner_id"),
                string(row, "place_id"), integer(row, "departure_at"), string(row, "meeting_point"),
                (int) integer(row, "capacity"), (int) integer(row, "confirmed"),
                Math.max(integer(row, "departure_at"), integer(row, "latest_departure_at")),
                integer(row, "cancelled") != 0);
    }

    private static Application readApplication(Cursor row) {
        return new Application(integer(row, "id"), integer(row, "ride_id"), string(row, "applicant_id"),
                integer(row, "created_at"), Status.valueOf(string(row, "status")));
    }

    private static long integer(Cursor row, String column) {
        return row.getLong(row.getColumnIndexOrThrow(column));
    }

    private static String string(Cursor row, String column) {
        return row.getString(row.getColumnIndexOrThrow(column));
    }

    private static String number(long number) { return Long.toString(number); }
}
