package com.hexp.campuscarpool;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import com.hexp.campuscarpool.data.CarpoolStore;
import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.CarpoolService;
import com.hexp.campuscarpool.domain.CommunityRecords.Category;
import com.hexp.campuscarpool.ui.PhaseTwoNavigation;

import org.junit.Test;

import java.time.Clock;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class StageTwoRouteProfileTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();

    @Test public void sharedNotesOpenFromEachAccountsProfileAndCarryRouteDestinations() {
        Session session = new Session(context);
        String previous = session.active();
        String token = Long.toString(SystemClock.elapsedRealtime());
        String gardenTitle = "园博园对接 " + token;
        String customTitle = "书店对接 " + token;
        try (CarpoolStore store = new CarpoolStore(context, "campus-carpool.db")) {
            var a = new CarpoolService(store, "demo_a", Clock.systemUTC()).community();
            var b = new CarpoolService(store, "demo_b", Clock.systemUTC()).community();
            long garden = a.publishNote("garden", null, null, Category.OUTDOORS, gardenTitle,
                    "园博园的周末散步记", Collections.emptyList());
            long custom = 0;
            try {
                custom = b.publishNote(null, "湖边书店", "东门外", Category.OTHER, customTitle,
                        "找到了新书店", Collections.emptyList());
                b.setNoteFavorite(garden, true);

                withProfile(session, "demo_a", activity -> {
                    tap(activity, "我的笔记");
                    awaitText(activity, gardenTitle);
                    assertFalse(hasText(activity, customTitle));
                    tap(activity, "我的收藏");
                    assertFalse(hasText(activity, gardenTitle));
                });
                withProfile(session, "demo_b", activity -> {
                    tap(activity, "我的笔记");
                    awaitText(activity, customTitle);
                    assertFalse(hasText(activity, gardenTitle));
                    tap(activity, customTitle);
                    awaitText(activity, "找到了新书店");
                    tap(activity, "查看路线");
                    awaitText(activity, "湖边书店");
                    awaitText(activity, "东门外");
                    awaitText(activity, "暂未收录该地点的参考路线");
                    assertFalse(hasText(activity, "比较与保存路线"));
                });
                withProfile(session, "demo_b", activity -> {
                    tap(activity, "我的收藏");
                    tap(activity, gardenTitle);
                    awaitText(activity, "园博园的周末散步记");
                    tap(activity, "查看路线");
                    awaitText(activity, "北京园博园");
                    awaitText(activity, "长辛店镇射击场路一带");
                    awaitText(activity, "比较与保存路线");
                });
            } finally {
                SQLiteDatabase db = store.getWritableDatabase();
                db.delete("place_notes", "id = ?", new String[]{Long.toString(garden)});
                if (custom > 0) db.delete("place_notes", "id = ?", new String[]{Long.toString(custom)});
            }
        } finally {
            if (previous == null) session.signOut();
            else session.signIn(previous, Session.DEMO_PASSWORD);
        }
    }

    private void withProfile(Session session, String account, Consumer<Activity> test) {
        assertTrue(session.signIn(account, Session.DEMO_PASSWORD));
        Intent intent = PhaseTwoNavigation.routes(context, null, null, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity = instrumentation.startActivitySync(intent);
        try {
            instrumentation.runOnMainSync(() -> activity.findViewById(R.id.nav_account).performClick());
            awaitText(activity, "我的笔记");
            test.accept(activity);
        } finally {
            instrumentation.runOnMainSync(activity::finish);
            instrumentation.waitForIdleSync();
        }
    }

    private View awaitText(Activity activity, String label) {
        long deadline = SystemClock.uptimeMillis() + 6000L;
        do {
            View view = textView(activity, label);
            if (view != null) return view;
            SystemClock.sleep(40);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Missing text: " + label);
    }

    private boolean hasText(Activity activity, String label) {
        return textView(activity, label) != null;
    }

    private View textView(Activity activity, String label) {
        AtomicReference<View> result = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> result.set(findText(activity.findViewById(R.id.main_content), label)));
        return result.get();
    }

    private void tap(Activity activity, String label) {
        View text = awaitText(activity, label);
        instrumentation.runOnMainSync(() -> {
            View current = text;
            while (!current.isClickable() && current.getParent() instanceof View parent) current = parent;
            assertTrue("Could not click " + label, current.performClick());
        });
    }

    private static View findText(View view, String label) {
        if (view instanceof TextView text && label.contentEquals(text.getText())) return text;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = findText(group.getChildAt(i), label);
                if (match != null) return match;
            }
        }
        return null;
    }
}
