package com.hexp.campuscarpool.ui;

import android.content.Context;
import android.content.Intent;

public final class PhaseTwoNavigation {
    static final String TARGET = "phaseTwoTarget";
    static final String ROUTES = "routes";
    static final String RIDES = "rides";
    static final String NOTE = "note";
    static final String ORIGIN_ID = "originId";
    static final String PLACE_ID = "placeId";
    static final String PLACE_NAME = "placeName";
    static final String ADDRESS = "address";
    static final String NOTE_ID = "noteId";
    static final String RIDE_ID = "rideId";

    private PhaseTwoNavigation() {}

    public static Intent routes(Context context, String placeId, String placeName, String address) {
        String catalogId = placeId == null || placeId.trim().isEmpty() ? null : placeId.trim();
        return main(context, ROUTES).putExtra(PLACE_ID, catalogId).putExtra(PLACE_NAME, placeName)
                .putExtra(ADDRESS, address);
    }

    public static Intent rideSearch(Context context, String originId, String placeId) {
        return main(context, RIDES).putExtra(ORIGIN_ID, originId).putExtra(PLACE_ID, placeId);
    }

    public static Intent publish(Context context, String originId, String placeId) {
        return new Intent(context, PublishRideActivity.class).putExtra(ORIGIN_ID, originId)
                .putExtra(PLACE_ID, placeId);
    }

    public static Intent note(Context context, long noteId) {
        return main(context, NOTE).putExtra(NOTE_ID, noteId);
    }

    public static Intent group(Context context, long rideId) {
        return new Intent(context, RideGroupActivity.class).putExtra(RIDE_ID, rideId);
    }

    private static Intent main(Context context, String target) {
        return new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(TARGET, target);
    }
}
