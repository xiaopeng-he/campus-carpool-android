package com.hexp.campuscarpool.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.RidePreferences;
import com.hexp.campuscarpool.domain.TripRecords.Application;
import com.hexp.campuscarpool.domain.TripRecords.ApplicationUpdate;
import com.hexp.campuscarpool.domain.TripRecords.Plan;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripRecords.Status;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class CarpoolStore extends SQLiteOpenHelper {
    private static final int SCHEMA_VERSION = 8;
    private static final String PLAN_QUERY = "SELECT p.*, COALESCE(r.id,0) AS ride_id FROM plans p "
            + "LEFT JOIN rides r ON r.plan_id = p.id";
    private static final String RIDE_QUERY = "SELECT r.*, "
            + "(SELECT COUNT(*) FROM applications a WHERE a.ride_id = r.id "
            + "AND a.status = 'CONFIRMED') AS confirmed FROM rides r";

    private final CommunityStore community;

    public CarpoolStore(Context context, String name) {
        super(context.getApplicationContext(), name, null, SCHEMA_VERSION);
        community = new CommunityStore(this, context.getApplicationContext());
    }

    public CommunityStore community() { return community; }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE plans (id INTEGER PRIMARY KEY, user_id TEXT NOT NULL, "
                + "place_id TEXT NOT NULL, route_id TEXT NOT NULL, route_name TEXT NOT NULL, "
                + "party_size INTEGER NOT NULL CHECK (party_size BETWEEN 1 AND 4), "
                + "departure_at INTEGER NOT NULL, duration_min INTEGER NOT NULL, "
                + "quote_cents INTEGER NOT NULL, quote_details TEXT NOT NULL)");
        createRideTables(db);
        db.execSQL("CREATE INDEX plans_user_idx ON plans(user_id)");
        createRideIndexes(db);
        addRidePreferences(db);
        addDemoColumn(db);
        addGroupColumn(db);
        CommunityStore.createTables(db);
        CommunityStore.createLikesTable(db);
    }

    private static void createRideTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE rides (id INTEGER PRIMARY KEY, plan_id INTEGER UNIQUE "
                + "REFERENCES plans(id), owner_id TEXT NOT NULL, origin_id TEXT NOT NULL, "
                + "place_id TEXT NOT NULL, departure_at INTEGER NOT NULL, "
                + "latest_departure_at INTEGER NOT NULL CHECK (latest_departure_at >= departure_at), "
                + "meeting_point TEXT NOT NULL, "
                + "capacity INTEGER NOT NULL CHECK (capacity BETWEEN 1 AND 3), "
                + "cancelled INTEGER NOT NULL DEFAULT 0 CHECK (cancelled IN (0,1)))");
        createApplications(db);
    }

    private static void createApplications(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE applications (id INTEGER PRIMARY KEY, ride_id INTEGER NOT NULL "
                + "REFERENCES rides(id), applicant_id TEXT NOT NULL, created_at INTEGER NOT NULL, "
                + "status TEXT NOT NULL CHECK (status IN ('PENDING','CONFIRMED','NOT_SELECTED','WITHDRAWN')), "
                + "UNIQUE (ride_id, applicant_id))");
    }

    private static void createRideIndexes(SQLiteDatabase db) {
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
        if (newVersion != SCHEMA_VERSION || oldVersion < 1 || oldVersion >= SCHEMA_VERSION) {
            throw new IllegalStateException("Unsupported schema upgrade: " + oldVersion + " → " + newVersion);
        }
        if (oldVersion < 6) upgradeRidesToVersion6(db, oldVersion);
        if (oldVersion < 7) CommunityStore.createTables(db);
        CommunityStore.createLikesTable(db);
    }

    private static void upgradeRidesToVersion6(SQLiteDatabase db, int oldVersion) {
        if (!hasRideColumn(db, "owner_id")) {
            // The original and management-only schemas both derive the owner from the plan.
            migrateLegacyRides(db, hasRideColumn(db, "cancelled"));
            addRidePreferences(db);
            addDemoColumn(db);
            addGroupColumn(db);
            return;
        }
        if (oldVersion < 3) addRidePreferences(db);
        if (oldVersion < 4) addDemoColumn(db);
        if (oldVersion < 5) addGroupColumn(db);
        db.execSQL("ALTER TABLE rides ADD COLUMN cancelled INTEGER NOT NULL DEFAULT 0 CHECK (cancelled IN (0,1))");
        db.execSQL("ALTER TABLE applications RENAME TO applications_legacy");
        createApplications(db);
        copyLegacyApplications(db);
        db.execSQL("CREATE INDEX applications_applicant_idx ON applications(applicant_id)");
    }

    private static boolean hasRideColumn(SQLiteDatabase db, String column) {
        try (Cursor rows = db.rawQuery("PRAGMA table_info(rides)", null)) {
            int name = rows.getColumnIndexOrThrow("name");
            while (rows.moveToNext()) if (column.equals(rows.getString(name))) return true;
            return false;
        }
    }

    private static void addGroupColumn(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE rides ADD COLUMN group_size INTEGER NOT NULL DEFAULT 0");
    }

    private static void addDemoColumn(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE rides ADD COLUMN is_demo INTEGER NOT NULL DEFAULT 0");
    }

    private static void addRidePreferences(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE rides ADD COLUMN window_preference TEXT NOT NULL DEFAULT 'DISCUSS'");
        db.execSQL("ALTER TABLE rides ADD COLUMN air_preference TEXT NOT NULL DEFAULT 'DISCUSS'");
        db.execSQL("ALTER TABLE rides ADD COLUMN luggage_preference TEXT NOT NULL DEFAULT 'DISCUSS'");
        db.execSQL("ALTER TABLE rides ADD COLUMN ride_note TEXT NOT NULL DEFAULT ''");
    }

    private static void migrateLegacyRides(SQLiteDatabase db, boolean hasManagement) {
        db.execSQL("ALTER TABLE applications RENAME TO applications_legacy");
        db.execSQL("ALTER TABLE rides RENAME TO rides_legacy");
        createRideTables(db);
        String latest = hasManagement ? "MAX(r.departure_at, r.latest_departure_at)" : "r.departure_at";
        String cancelled = hasManagement ? "r.cancelled" : "0";
        db.execSQL("INSERT INTO rides (id, plan_id, owner_id, origin_id, place_id, departure_at, "
                        + "latest_departure_at, meeting_point, capacity, cancelled) "
                        + "SELECT r.id, r.plan_id, p.user_id, ?, p.place_id, r.departure_at, "
                        + latest + ", r.meeting_point, r.capacity, " + cancelled
                        + " FROM rides_legacy r JOIN plans p ON p.id = r.plan_id",
                new Object[]{Catalog.CAMPUS_ID});
        copyLegacyApplications(db);
        db.execSQL("DROP TABLE rides_legacy");
        createRideIndexes(db);
    }

    private static void copyLegacyApplications(SQLiteDatabase db) {
        db.execSQL("INSERT INTO applications (id, ride_id, applicant_id, created_at, status) "
                + "SELECT id, ride_id, applicant_id, created_at, status FROM applications_legacy");
        db.execSQL("DROP TABLE applications_legacy");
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

    public long insertRide(long planId, String ownerId, String originId, String placeId,
                           long departureAt, long latestDepartureAt, String meetingPoint, int capacity,
                           RidePreferences preferences) {
        return insertRide(planId, ownerId, originId, placeId, departureAt, latestDepartureAt, meetingPoint,
                capacity, preferences, false, 0);
    }

    public long insertGroupRide(String ownerId, String originId, String placeId, long earliest,
                                long latest, String meeting, int capacity, RidePreferences preferences, int groupSize) {
        return insertRide(0, ownerId, originId, placeId, earliest, latest, meeting, capacity,
                preferences, false, groupSize);
    }

    public void insertDemoRide(String ownerId, long departureAt, long latestDepartureAt,
                               RidePreferences preferences) {
        insertRide(0, ownerId, Catalog.CAMPUS_ID, "west", departureAt, latestDepartureAt,
                "校区东门", 2, preferences, true, 0);
    }

    private long insertRide(long planId, String ownerId, String originId, String placeId,
                            long departureAt, long latestDepartureAt, String meetingPoint, int capacity,
                            RidePreferences preferences, boolean demo, int groupSize) {
        ContentValues values = new ContentValues();
        if (planId == 0) values.putNull("plan_id");
        else values.put("plan_id", planId);
        values.put("owner_id", ownerId);
        values.put("origin_id", originId);
        values.put("place_id", placeId);
        values.put("departure_at", departureAt);
        values.put("latest_departure_at", latestDepartureAt);
        values.put("meeting_point", meetingPoint);
        values.put("capacity", capacity);
        values.put("window_preference", preferences.window().name());
        values.put("air_preference", preferences.air().name());
        values.put("luggage_preference", preferences.luggage().name());
        values.put("ride_note", preferences.note());
        values.put("is_demo", demo ? 1 : 0);
        values.put("group_size", groupSize);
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
            filter.append(" AND r.place_id = ?");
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
        return rides(RIDE_QUERY + " WHERE r.owner_id = ? ORDER BY r.departure_at, r.id",
                new String[]{userId});
    }

    /** Results for the passenger, withdrawals for the host. Pending requests have a separate prompt. */
    public List<ApplicationUpdate> applicationUpdates(String account, long now) {
        String sql = "SELECT a.*, r.place_id, r.departure_at, r.cancelled FROM applications a "
                + "JOIN rides r ON r.id = a.ride_id WHERE r.latest_departure_at > ? AND ("
                + "(a.applicant_id = ? AND ((r.cancelled = 0 AND a.status IN (?, ?)) "
                + "OR (r.cancelled = 1 AND a.status IN (?, ?)))) "
                + "OR (r.owner_id = ? AND r.cancelled = 0 AND a.status = ?)) "
                + "ORDER BY r.cancelled DESC, r.departure_at, a.id DESC";
        String[] args = {number(now), account, Status.CONFIRMED.name(), Status.NOT_SELECTED.name(),
                Status.PENDING.name(), Status.CONFIRMED.name(), account, Status.WITHDRAWN.name()};
        List<ApplicationUpdate> updates = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(sql, args)) {
            while (rows.moveToNext()) {
                updates.add(new ApplicationUpdate(readApplication(rows), string(rows, "place_id"),
                        integer(rows, "departure_at"), integer(rows, "cancelled") != 0));
            }
        }
        return updates;
    }

    public Map<Long, Integer> pendingApplicationsForOwner(String userId, long now) {
        Map<Long, Integer> pending = new LinkedHashMap<>();
        String sql = "SELECT r.id, COUNT(CASE WHEN a.status = ? THEN 1 END) AS pending "
                + "FROM rides r JOIN applications a ON a.ride_id = r.id "
                + "WHERE r.owner_id = ? AND r.cancelled = 0 AND r.latest_departure_at > ? "
                + "GROUP BY r.id, r.capacity "
                + "HAVING pending > 0 AND COUNT(CASE WHEN a.status = ? THEN 1 END) < r.capacity "
                + "ORDER BY r.latest_departure_at, r.id";
        try (Cursor rows = getReadableDatabase().rawQuery(sql,
                new String[]{Status.PENDING.name(), userId, number(now), Status.CONFIRMED.name()})) {
            while (rows.moveToNext()) pending.put(rows.getLong(0), rows.getInt(1));
        }
        return pending;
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
        long planId = row.isNull(row.getColumnIndexOrThrow("plan_id")) ? 0 : integer(row, "plan_id");
        return new Ride(integer(row, "id"), planId, string(row, "owner_id"), string(row, "origin_id"),
                string(row, "place_id"), integer(row, "departure_at"), integer(row, "latest_departure_at"),
                string(row, "meeting_point"),
                (int) integer(row, "capacity"), (int) integer(row, "confirmed"),
                new RidePreferences(RidePreferences.Window.valueOf(string(row, "window_preference")),
                        RidePreferences.Air.valueOf(string(row, "air_preference")),
                        RidePreferences.Luggage.valueOf(string(row, "luggage_preference")), string(row, "ride_note")),
                integer(row, "is_demo") == 1, (int) integer(row, "group_size"),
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
