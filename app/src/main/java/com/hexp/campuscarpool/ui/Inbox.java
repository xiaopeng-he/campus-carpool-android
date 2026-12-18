package com.hexp.campuscarpool.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.RideSearch.Match;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripTime;

/** Shared list surfaces and compact actions for the four primary destinations. */
final class Inbox {
    static final int TEAL = 0xff00796b;
    static final int AMBER = 0xff995400;
    static final int VIOLET = 0xff7042ab;

    private Inbox() {}

    static Drawable glyph(Context context, int id, int color, int size) {
        Drawable d = context.getDrawable(id).mutate();
        d.setTint(color);
        d.setBounds(0, 0, Ui.dp(context, size), Ui.dp(context, size));
        return d;
    }

    static Button action(Context c, String title, int icon, View.OnClickListener click) {
        Button b = Ui.button(c, title, false, click);
        b.setBackground(Ui.surface(c, 0, 24, 0));
        Ui.pad(b, 12, 6);
        if (icon != 0) Ui.leading(b, icon, 19);
        return b;
    }

    static Button shortcut(Context c, String label, int icon, int tint, View.OnClickListener click) {
        Button b = action(c, label, 0, click);
        b.setTextColor(Ui.INK);
        b.setCompoundDrawablesRelative(glyph(c, icon, tint, 22), null, null, null);
        b.setCompoundDrawablePadding(Ui.dp(c, 8));
        Ui.pad(b, 4, 8);
        b.setMinHeight(Ui.dp(c, 54));
        return b;
    }

    static Button compose(Context c, String text, int icon, View.OnClickListener click) {
        Button b = Ui.button(c, text, false, click);
        b.setBackground(Ui.surface(c, 0xffc2e7ff, 17, 0));
        b.setTextColor(0xff001d35);
        b.setCompoundDrawablesRelative(glyph(c, icon, 0xff001d35, 24), null, null, null);
        b.setCompoundDrawablePadding(Ui.dp(c, 12));
        Ui.pad(b, 20, 12);
        b.setMinHeight(Ui.dp(c, 56));
        b.setTextSize(15);
        return b;
    }

    static TextView label(Context c, String text) {
        TextView label = Ui.text(c, text, 14, Ui.MUTED, true);
        Ui.pad(label, 12, 8);
        label.setAccessibilityHeading(true);
        return label;
    }

    static LinearLayout group(LinearLayout parent, int top) {
        Context c = parent.getContext();
        LinearLayout group = Ui.column(c);
        group.setBackground(Ui.shape(c, Ui.SURFACE, 24, 0));
        group.setClipToOutline(true);
        Ui.add(parent, group, top);
        return group;
    }

    static void line(LinearLayout group) {
        Context c = group.getContext();
        View line = new View(c);
        line.setBackgroundColor(0xffe8ecf1);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Ui.dp(c, 1));
        p.setMarginStart(Ui.dp(c, 64));
        group.addView(line, p);
    }

    static LinearLayout item(LinearLayout parent, int icon, int tint, String title, String subtitle,
                             String end, View.OnClickListener click) {
        Context c = parent.getContext();
        LinearLayout row = Ui.row(c);
        row.setMinimumHeight(Ui.dp(c, 54));
        Ui.pad(row, 12, subtitle == null ? 6 : 12);
        ImageView image = new ImageView(c);
        image.setImageDrawable(glyph(c, icon, tint, 24));
        image.setScaleType(ImageView.ScaleType.CENTER);
        row.addView(image, new LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 40)));
        LinearLayout lines = Ui.column(c);
        Ui.pad(lines, 12, 0);
        Ui.add(lines, Ui.text(c, title, 16, Ui.INK, subtitle != null), 0);
        if (subtitle != null) Ui.add(lines, Ui.text(c, subtitle, 14, Ui.MUTED, false), 2);
        Ui.weight(row, lines);
        if (end != null) {
            TextView count = Ui.text(c, end, 14, Ui.MUTED, false);
            Ui.pad(count, 6, 0);
            Ui.fit(row, count);
        } else if (click != null) {
            ImageView arrow = new ImageView(c);
            arrow.setImageDrawable(glyph(c, R.drawable.ic_inbox_chevron, 0xff747775, 20));
            Ui.fit(row, arrow);
        }
        if (click != null) Ui.clickable(row, click);
        Ui.add(parent, row, 0);
        return row;
    }

    static String initial(String account, String name) {
        if ("同学 A".equals(name) || "同学 B".equals(name)) return name.substring(name.length() - 1);
        if (name.isEmpty()) return "demo_a".equals(account) ? "A" : "B";
        return name.substring(0, name.offsetByCodePoints(0, 1));
    }

    static TextView avatar(Context c, String account, String name) {
        TextView face = Ui.text(c, initial(account, name), 19, Ui.WHITE, false);
        face.setGravity(Gravity.CENTER);
        face.setBackground(Ui.shape(c, "demo_a".equals(account) ? 0xff1e69b8 : VIOLET, 30, 0));
        face.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return face;
    }

    static void trip(LinearLayout parent, Match match, String tag, boolean canApply, Session session, View.OnClickListener click) {
        Context c = parent.getContext();
        Ride ride = match.ride();
        LinearLayout row = Ui.row(c);
        row.setGravity(Gravity.TOP);
        Ui.pad(row, 12, 16);
        String author = session.displayNameFor(ride.ownerId());
        int size = Ui.dp(c, 40);
        row.addView(avatar(c, ride.ownerId(), author), new LinearLayout.LayoutParams(size, size));
        LinearLayout body = Ui.column(c);
        body.setPaddingRelative(Ui.dp(c, 12), 0, Ui.dp(c, 2), 0);
        Ui.weight(row, body);
        LinearLayout first = Ui.row(c);
        String time = TripTime.displayWindow(match.earliest(), match.latest());
        int start = time.lastIndexOf(' ') + 1;
        Ui.weight(first, Ui.text(c, author, 16, Ui.INK, true));
        if (start > 0) Ui.fit(first, Ui.text(c, time.substring(0, start - 1), 12, Ui.MUTED, false));
        Ui.add(body, first, 0);
        String title = Catalog.ridePlace(ride.originId()).name() + " → " + Catalog.ridePlace(ride.placeId()).name();
        Ui.add(body, Ui.text(c, title, 16, Ui.INK, true), 3);
        String window = time.substring(start);
        TextView when = Ui.text(c, "共同出发  " + window, 14, Ui.ON_CONTAINER, false);
        if (when.getPaint().measureText(when.getText().toString())
                > Ui.dp(c, c.getResources().getConfiguration().screenWidthDp - 98)) {
            when.setText(c.getString(R.string.common_window_stacked, window));
        }
        Ui.add(body, when, 4);
        Ui.caption(body, "集合点  " + ride.meetingPoint());
        if (ride.groupSize() > 0) Ui.caption(body, "发起方 " + ride.groupSize() + " 人，占 " + ride.occupiedSeats() + " 座");
        String extra = ride.preferences().summary();
        String note = ride.preferences().note();
        if (!note.isEmpty()) extra += (extra.isEmpty() ? "" : " · ") + note;
        if (!extra.isEmpty()) {
            TextView snippet = Ui.caption(body, extra);
            snippet.setMaxLines(2);
            snippet.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        Ui.add(body, Ui.text(c, tag + " · 剩余 " + ride.remaining() + " 人" +
                (ride.demo() ? " · 演示行程" : ""), 13, TEAL, false), 6);
        TextView details = Ui.text(c, canApply ? "查看与申请" : "查看详情", 14, Ui.PRIMARY, true);
        details.setGravity(Gravity.END);
        details.setCompoundDrawablesRelative(null, null, glyph(c, R.drawable.ic_md_arrow, Ui.PRIMARY, 18), null);
        details.setCompoundDrawablePadding(Ui.dp(c, 6));
        Ui.add(body, details, 10);
        Ui.clickable(row, click);
        Ui.add(parent, row, 0);
    }
}
