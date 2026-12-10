package com.hexp.campuscarpool.domain;

import java.util.List;

public final class RoutePlanning {
    private RoutePlanning() {}

    public record Destination(String placeId, String name, String address) {}

    public static Destination resolve(String placeId, String placeName, String address) {
        for (Catalog.Place place : Catalog.places()) {
            if (place.id().equals(placeId)) {
                return new Destination(place.id(), place.name(), place.address());
            }
        }
        if (Catalog.CAMPUS_ID.equals(placeId)) {
            return new Destination(null, Catalog.ORIGIN, "中央民族大学丰台校区");
        }
        return new Destination(null, clean(placeName), clean(address));
    }

    public static boolean isDirectTaxi(Catalog.Route route) {
        List<Catalog.Segment> segments = route.segments();
        return segments.size() == 1 && segments.get(0).shared();
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
