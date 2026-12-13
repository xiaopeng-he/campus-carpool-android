package com.hexp.campuscarpool.domain;

/** The shared route-to-carpool handoff uses catalog IDs, never display names. */
public record RideRouteLink(String originId, String placeId) {
    public RideRouteLink {
        if (!known(originId) || !known(placeId) || originId.equals(placeId)) {
            throw new RuleViolation("起点和终点必须是目录中不同的地点。");
        }
    }

    public static RideRouteLink fromSelection(String originId, String placeId) {
        if (!known(originId) || !known(placeId) || originId.equals(placeId)) return null;
        return new RideRouteLink(originId, placeId);
    }

    private static boolean known(String id) {
        if (id == null) return false;
        return Catalog.ridePlaces().stream().anyMatch(place -> place.id().equals(id));
    }
}
