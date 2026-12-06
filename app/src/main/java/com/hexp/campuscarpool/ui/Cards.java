package com.hexp.campuscarpool.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.RideSearch.Match;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripTime;

final class Cards {
    private Cards() {}

    static FrameLayout photoPanel(Context context, int photo, int shade, int edge) {
        FrameLayout panel = new FrameLayout(context);
        panel.setBackground(Ui.shape(context, edge, 20, 0));
        panel.setClipToOutline(true);

        ImageView image = new ImageView(context);
        image.setImageResource(photo);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        panel.addView(image, new FrameLayout.LayoutParams(-1, -1));

        View overlay = new View(context);
        overlay.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{shade, edge}));
        panel.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        return panel;
    }

    static LinearLayout titleCard(Context context, String tag, String title, String subtitle) {
        LinearLayout card = Ui.card(context, Ui.FOREST);
        Ui.pad(card, 18, 17);
        LinearLayout row = Ui.row(context);
        Ui.fit(row, Ui.badge(context, tag, Ui.LIME, Ui.FOREST));
        Ui.add(card, row, 0);
        TextView heading = Ui.text(context, title, 27, Ui.WHITE, true);
        heading.setAccessibilityHeading(true);
        Ui.add(card, heading, 10);
        Ui.add(card, Ui.text(context, subtitle, 14, 0xffe1ecde, false), 4);
        return card;
    }

    static LinearLayout listCard(Context context, String title, String tag, boolean highlight) {
        LinearLayout card = Ui.card(context, Ui.SURFACE);
        LinearLayout row = Ui.row(context);
        Ui.weight(row, Ui.text(context, title, 18, Ui.INK, true));
        Ui.fit(row, Ui.badge(context, tag, highlight ? Ui.SAGE : Ui.CREAM, Ui.FOREST));
        Ui.add(card, row, 0);
        return card;
    }

    static LinearLayout ride(Context context, Ride ride, String tag) {
        return ride(context, ride, tag, TripTime.displayWindow(ride.departureAt(), ride.latestDepartureAt()));
    }

    static LinearLayout match(Context context, Match match, String tag) {
        return ride(context, match.ride(), tag,
                "共同出发  " + TripTime.displayWindow(match.earliest(), match.latest()));
    }

    private static LinearLayout ride(Context context, Ride ride, String tag, String time) {
        String title = Catalog.ridePlace(ride.placeId()).name();
        LinearLayout card = listCard(context, title, tag, ride.remaining() > 0);
        if (ride.demo()) Ui.caption(card, "演示行程");
        Ui.caption(card, "出发地  " + Catalog.ridePlace(ride.originId()).name());
        Ui.add(card, Ui.text(context, time, 15, Ui.INK, true), 9);
        Ui.caption(card, "集合点  " + ride.meetingPoint());
        if (ride.groupSize() > 0) Ui.caption(card, "发起方 " + ride.groupSize() + " 人，占 " + ride.occupiedSeats() + " 座");
        String preferences = ride.preferences().summary();
        if (!preferences.isEmpty()) {
            Ui.add(card, Ui.badge(context, preferences, Ui.SAGE, Ui.FOREST), 8);
        }
        if (!ride.preferences().note().isEmpty()) {
            TextView note = Ui.caption(card, ride.preferences().note());
            note.setMaxLines(2);
            note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        LinearLayout info = Ui.row(context);
        Ui.weight(info, Ui.text(context, "发起人  " + new Session(context).displayNameFor(ride.ownerId()), 13, Ui.MUTED, false));
        TextView capacity = Ui.text(context, "剩余 " + ride.remaining() + " 人", 14, Ui.GREEN, true);
        capacity.setGravity(Gravity.END);
        Ui.fit(info, capacity);
        Ui.add(card, info, 8);
        return card;
    }
}
