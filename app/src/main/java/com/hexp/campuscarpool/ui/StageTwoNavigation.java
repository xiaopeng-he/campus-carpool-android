package com.hexp.campuscarpool.ui;

import android.content.Context;
import android.content.Intent;

public final class StageTwoNavigation {
    static final String SHOW_ROUTES = "com.hexp.campuscarpool.SHOW_ROUTE_PLANNING";
    static final String SEARCH_RIDES = "com.hexp.campuscarpool.SEARCH_ROUTE_RIDES";
    public static final String OPEN_NOTE = "com.hexp.campuscarpool.OPEN_NOTE_DETAIL";
    public static final String ORIGIN_ID = "originId";
    public static final String PLACE_ID = "placeId";
    public static final String PLACE_NAME = "placeName";
    public static final String ADDRESS = "address";
    public static final String NOTE_ID = "noteId";

    private StageTwoNavigation() {}

    public static Intent routePlanning(Context context, String placeId, String placeName, String address) {
        return new Intent(context, MainActivity.class).setAction(SHOW_ROUTES)
                .putExtra(PLACE_ID, placeId).putExtra(PLACE_NAME, placeName).putExtra(ADDRESS, address);
    }

    public static Intent rideSearch(Context context, String originId, String placeId) {
        return new Intent(context, MainActivity.class).setAction(SEARCH_RIDES)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(ORIGIN_ID, originId).putExtra(PLACE_ID, placeId);
    }

    public static Intent noteDetail(Context context, long noteId) {
        return new Intent(OPEN_NOTE).setPackage(context.getPackageName()).putExtra(NOTE_ID, noteId);
    }

    static Intent publishRide(Context context, String originId, String placeId) {
        return new Intent(context, PublishRideActivity.class)
                .putExtra(ORIGIN_ID, originId).putExtra(PLACE_ID, placeId);
    }
}
