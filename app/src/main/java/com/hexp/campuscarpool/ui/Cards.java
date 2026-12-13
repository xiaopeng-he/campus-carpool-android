package com.hexp.campuscarpool.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hexp.campuscarpool.R;
import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripTime;

final class Cards {
    private Cards() {}

    static void illustration(LinearLayout parent, int art, String title, String description) {
        Context context = parent.getContext();
        ImageView picture = new ImageView(context);
        picture.setImageResource(art);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Ui.space(parent, 24);
        parent.addView(picture, new LinearLayout.LayoutParams(-1, Ui.dp(context, 112)));
        TextView heading = Ui.text(context, title, 20, Ui.INK, false);
        heading.setGravity(Gravity.CENTER);
        Ui.add(parent, heading, 12);
        TextView explanation = Ui.caption(parent, description);
        explanation.setGravity(Gravity.CENTER);
        Ui.pad(explanation, 12, 4);
    }

    static LinearLayout titleCard(Context context, String tag, String title, String subtitle) {
        LinearLayout card = Ui.card(context, Ui.SURFACE);
        LinearLayout row = Ui.row(context);
        TextView heading = Ui.text(context, title, 22, Ui.INK, true);
        heading.setAccessibilityHeading(true);
        heading.setPaddingRelative(0, 0, Ui.dp(context, 8), 0);
        Ui.weight(row, heading);
        Ui.fit(row, Ui.badge(context, tag, Ui.SECONDARY_CONTAINER, Ui.ON_CONTAINER));
        Ui.add(card, row, 0);
        Ui.caption(card, subtitle);
        return card;
    }

    static LinearLayout listCard(Context context, String title, String tag, boolean highlight) {
        LinearLayout card = Ui.card(context, Ui.SURFACE);
        LinearLayout row = Ui.row(context);
        TextView heading = Ui.text(context, title, Ui.SECTION, Ui.INK, true);
        heading.setPaddingRelative(0, 0, Ui.dp(context, 8), 0);
        Ui.weight(row, heading);
        Ui.fit(row, Ui.badge(context, tag, highlight ? Ui.SECONDARY_CONTAINER : Ui.TINT, Ui.ON_CONTAINER));
        Ui.add(card, row, 0);
        return card;
    }

    static LinearLayout ride(Context context, Ride ride, String tag) {
        return ride(context, ride, tag, TripTime.displayWindow(ride.departureAt(), ride.latestDepartureAt()));
    }

    private static LinearLayout ride(Context context, Ride ride, String tag, String time) {
        String title = Catalog.ridePlace(ride.placeId()).name();
        LinearLayout card = Ui.card(context, Ui.SURFACE);
        int clockStart = time.lastIndexOf(' ') + 1;
        LinearLayout status = Ui.row(context);
        String date = clockStart > 0 ? time.substring(0, clockStart - 1) : "";
        TextView day = Ui.text(context, date, 14, Ui.MUTED, false);
        Ui.leading(day, R.drawable.ic_md_clock, 18);
        Ui.weight(status, day);
        boolean open = ride.remaining() > 0 && !ride.cancelled();
        Ui.fit(status, Ui.badge(context, tag, open ? Ui.SECONDARY_CONTAINER : Ui.BAR,
                open ? Ui.ON_CONTAINER : Ui.MUTED));
        Ui.add(card, status, 0);
        TextView clock = Ui.text(context, time.substring(clockStart), 25, Ui.PRIMARY, true);
        Ui.add(card, clock, 4);
        TextView origin = Ui.text(context, "出发地  " + Catalog.ridePlace(ride.originId()).name(), 15, Ui.INK, false);
        Ui.leading(origin, R.drawable.ic_md_origin, 20);
        Ui.add(card, origin, 12);
        TextView destination = Ui.text(context, title, 18, Ui.INK, true);
        Ui.leading(destination, R.drawable.ic_md_pin, 20);
        Ui.add(card, destination, 6);
        TextView meeting = Ui.caption(card, "集合点  " + ride.meetingPoint());
        meeting.setPaddingRelative(Ui.dp(context, 28), 0, 0, 0);
        if (ride.groupSize() > 0) Ui.caption(card, "发起方 " + ride.groupSize() + " 人，占 " + ride.occupiedSeats() + " 座");
        String preferences = ride.preferences().summary();
        if (!preferences.isEmpty()) {
            Ui.space(card, 12);
            Ui.fit(card, Ui.badge(context, preferences, Ui.TINT, Ui.ON_CONTAINER));
        }
        if (!ride.preferences().note().isEmpty()) {
            TextView note = Ui.caption(card, ride.preferences().note());
            note.setMaxLines(2);
            note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        View divider = new View(context);
        divider.setBackgroundColor(Ui.OUTLINE);
        Ui.space(card, 12);
        card.addView(divider, new LinearLayout.LayoutParams(-1, Ui.dp(context, 1)));
        LinearLayout info = Ui.row(context);
        Ui.weight(info, Ui.text(context, "发起人  " + new Session(context).displayNameFor(ride.ownerId())
                + (ride.demo() ? " · 演示行程" : ""), 13, Ui.MUTED, false));
        TextView capacity = Ui.text(context, "剩余 " + ride.remaining() + " 人", 14, Ui.PRIMARY, true);
        capacity.setGravity(Gravity.END);
        Ui.fit(info, capacity);
        Ui.add(card, info, 8);
        return card;
    }
}
