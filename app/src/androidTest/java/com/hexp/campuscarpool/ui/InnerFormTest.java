package com.hexp.campuscarpool.ui;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.TripTime;

import org.junit.Test;

import java.time.LocalDate;
import java.util.function.Consumer;

import static org.junit.Assert.*;

public final class InnerFormTest {
    private final Instrumentation runner = InstrumentationRegistry.getInstrumentation();
    private final Context context = runner.getTargetContext();

    private void inspect(Intent intent, Consumer<Activity> check) {
        Session session = new Session(context);
        String previous = session.active();
        assertTrue(session.signIn("demo_a", Session.DEMO_PASSWORD));
        try {
            Activity page = runner.startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            try {
                runner.runOnMainSync(() -> check.accept(page));
                runner.waitForIdleSync();
            } finally {
                runner.runOnMainSync(page::finish);
            }
        } finally {
            if (previous == null) session.signOut();
            else session.signIn(previous, Session.DEMO_PASSWORD);
        }
    }

    private static TextView text(View root, String value) {
        if (root instanceof TextView view && value.contentEquals(view.getText())) return view;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView hit = text(group.getChildAt(i), value);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static TextView field(Activity page, int id) {
        return page.findViewById(id);
    }

    @Test public void emptyRideGuidesToFirstMissingFieldOnly() {
        inspect(new Intent(context, PublishRideActivity.class), page -> {
            View root = page.findViewById(R.id.detail_root);
            text(root, "确认发布").performClick();
            assertNotNull(text(root, "请选择出发地。"));
            assertNull(text(root, "请选择同行人数。"));
            assertFalse(page.isFinishing());
        });
    }

    @Test public void correctingOneFieldKeepsTimeAndMeetingAndRecomputesVacancies() {
        inspect(PhaseTwoNavigation.publish(context, Catalog.CAMPUS_ID, "west"), page -> {
            View root = page.findViewById(R.id.detail_root);
            TextView publish = text(root, "确认发布");
            publish.performClick();
            assertNotNull(text(root, "请填写集合点，限 1 至 60 字。"));
            field(page, R.id.meeting_point).setText("东门");
            assertNull(text(root, "请填写集合点，限 1 至 60 字。"));
            field(page, R.id.publish_date).setText(LocalDate.now(TripTime.ZONE).plusDays(1).toString());
            field(page, R.id.publish_earliest).setText("16:00");
            field(page, R.id.publish_latest).setText("15:00");
            publish.performClick();
            assertNotNull(text(root, "最晚出发时间不能早于最早出发时间。"));
            field(page, R.id.publish_latest).setText("17:00");
            field(page, R.id.publish_people).setText("2");
            field(page, R.id.publish_seats).setText("1");
            publish.performClick();
            assertNotNull(text(root, "请增加占座数，或调整同行人数。"));
            field(page, R.id.publish_seats).setText("3");
            assertNotNull(text(root, "还可邀请 1 位同学同行"));
            assertEquals("东门", field(page, R.id.meeting_point).getText().toString());
            assertEquals("16:00", field(page, R.id.publish_earliest).getText().toString());
            assertTrue(publish.isEnabled());
        });
    }

    @Test public void noteWarnsAtCharacterLimitAndKeepsBody() {
        inspect(new Intent(context, PlaceNoteEditorActivity.class), page -> {
            View root = page.findViewById(R.id.detail_root);
            TextView submit = text(page.findViewById(R.id.detail_actions), "发布笔记");
            StringBuilder title = new StringBuilder();
            for (int i = 0; i < 41; i++) title.appendCodePoint(0x1f68c);
            field(page, R.id.note_title).setText(title);
            field(page, R.id.note_body).setText("在校门口见");
            assertNotNull(text(root, "41 / 40"));
            submit.performClick();
            assertNotNull(text(root, "标题请填写 1 至 40 字。"));
            field(page, R.id.note_title).setText("校门");
            submit.performClick();
            assertNotNull(text(root, "请填写地点名称，或从目录选择。"));
            assertEquals("在校门口见", field(page, R.id.note_body).getText().toString());
        });
    }
}
