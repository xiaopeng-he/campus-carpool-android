package com.hexp.campuscarpool.domain;

public final class RoutePlanning {
    private RoutePlanning() {}

    public record Endpoint(String placeId, String name, String address) {
        public boolean selected() {
            return placeId != null || !name.isEmpty() || !address.isEmpty();
        }
    }

    public static Endpoint resolve(String placeId, String placeName, String address) {
        for (Catalog.Place place : Catalog.ridePlaces()) {
            if (place.id().equals(placeId)) {
                return new Endpoint(place.id(), place.name(), place.address());
            }
        }
        return new Endpoint(null, clean(placeName), clean(address));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
