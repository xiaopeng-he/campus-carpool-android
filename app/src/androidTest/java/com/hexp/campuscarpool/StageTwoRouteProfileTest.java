package com.hexp.campuscarpool;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import com.hexp.campuscarpool.data.CarpoolStore;
import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.ProfileNotes.Note;
import com.hexp.campuscarpool.ui.StageTwoNavigation;

import org.junit.Test;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class StageTwoRouteProfileTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();

    @Test public void noteLinksPreselectKnownDestinationsAndShowUnlistedPlaces() {
        Session session = new Session(context);
        String previous = session.active();
        assertTrue(session.signIn("demo_b", Session.DEMO_PASSWORD));
        try {
            List<String> garden = pageText(StageTwoNavigation.routePlanning(context, "garden", null, null));
            assertTrue(garden.contains("北京园博园"));
            assertTrue(garden.contains("长辛店镇射击场路一带"));
            assertTrue(garden.contains("比较交通方案"));

            List<String> unlisted = pageText(StageTwoNavigation.routePlanning(context, null, "湖边书店", "东门外"));
            assertTrue(unlisted.contains("湖边书店"));
            assertTrue(unlisted.contains("东门外"));
            assertTrue(unlisted.contains("暂未收录该地点的参考路线。"));
            assertFalse(unlisted.contains("比较交通方案"));
        } finally {
            if (previous == null) session.signOut();
            else session.signIn(previous, Session.DEMO_PASSWORD);
        }
        Intent note = StageTwoNavigation.noteDetail(context, 24L);
        assertEquals(context.getPackageName(), note.getPackage());
        assertEquals(StageTwoNavigation.OPEN_NOTE, note.getAction());
        assertEquals(24L, note.getLongExtra(StageTwoNavigation.NOTE_ID, 0L));
    }

    @Test public void profileListsOnlyNotesAuthoredOrFavoritedByTheActiveAccount() {
        String database = "stage-two-profile-test.db";
        context.deleteDatabase(database);
        try (CarpoolStore store = new CarpoolStore(context, database)) {
            CarpoolService a = new CarpoolService(store, "demo_a", Clock.systemUTC());
            CarpoolService b = new CarpoolService(store, "demo_b", Clock.systemUTC());
            assertFalse(a.listMyNotes().available());
            SQLiteDatabase db = store.getWritableDatabase();
            db.execSQL("CREATE TABLE place_notes (id INTEGER PRIMARY KEY, author_id TEXT, "
                    + "title TEXT, place_name TEXT, created_at INTEGER)");
            db.execSQL("CREATE TABLE note_favorites (user_id TEXT, note_id INTEGER, PRIMARY KEY(user_id, note_id))");
            db.execSQL("INSERT INTO place_notes VALUES (11, 'demo_a', '周末去园博园散步', '北京园博园', 1)");
            db.execSQL("INSERT INTO place_notes VALUES (12, 'demo_b', '周六看书', '首都图书馆', 2)");
            db.execSQL("INSERT INTO note_favorites VALUES ('demo_b', 11)");

            assertTrue(a.listMyNotes().available());
            assertEquals(List.of(new Note(11, "周末去园博园散步", "北京园博园", 1)), a.listMyNotes().authored());
            assertTrue(a.listMyNotes().favorites().isEmpty());
            assertEquals(List.of(new Note(12, "周六看书", "首都图书馆", 2)), b.listMyNotes().authored());
            assertEquals(List.of(new Note(11, "周末去园博园散步", "北京园博园", 1)), b.listMyNotes().favorites());
        } finally {
            context.deleteDatabase(database);
        }
    }

    private List<String> pageText(Intent intent) {
        Activity activity = instrumentation.startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            List<String> labels = new ArrayList<>();
            instrumentation.runOnMainSync(() -> collectText(activity.findViewById(R.id.main_content), labels));
            return labels;
        } finally {
            instrumentation.runOnMainSync(activity::finish);
            instrumentation.waitForIdleSync();
        }
    }

    private static void collectText(View view, List<String> labels) {
        if (view instanceof TextView text) labels.add(text.getText().toString());
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) collectText(group.getChildAt(i), labels);
        }
    }
}
