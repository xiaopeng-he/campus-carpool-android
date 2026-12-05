package com.hexp.campuscarpool.ui;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.hexp.campuscarpool.data.Session;
import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.RideSearch.Match;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripTime;

final class Cards {
    private Cards() {}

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
        return ride(context, ride, tag, Catalog.place(ride.placeId()).name(),
                TripTime.display(ride.departureAt()));
    }

    static LinearLayout match(Context context, Match match) {
        Ride ride = match.ride();
        String route = Catalog.place(ride.originId()).name() + " → " + Catalog.place(ride.placeId()).name();
        return ride(context, ride, "招募中", route,
                "共同出发  " + TripTime.displayRange(match.earliest(), match.latest()));
    }

    private static LinearLayout ride(Context context, Ride ride, String tag, String title, String time) {
        LinearLayout card = listCard(context, title, tag, ride.remaining() > 0);
        Ui.add(card, Ui.text(context, time, 15, Ui.INK, true), 9);
        Ui.caption(card, "集合点  " + ride.meetingPoint());
        LinearLayout info = Ui.row(context);
        Ui.weight(info, Ui.text(context, "发起人  " + Session.displayName(ride.ownerId()), 13, Ui.MUTED, false));
        TextView capacity = Ui.text(context, "剩余 " + ride.remaining() + " 人", 14, Ui.GREEN, true);
        capacity.setGravity(Gravity.END);
        Ui.fit(info, capacity);
        Ui.add(card, info, 8);
        return card;
    }
}
