package com.hexp.campuscarpool.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Offline Beijing street-map model: real WGS-84 coordinates, WGS84->GCJ02 transform,
 * Web Mercator pixel mapping aligned to assets/beijing_offline_map.jpg (z=12, 6x6 tiles),
 * Haversine distance, and multi-leg route geometry.
 */
public final class CampusMap {
    public static final String OFFLINE_MAP_ASSET = "beijing_offline_map.jpg";
    public static final int MAP_ZOOM = 12;
    public static final int TILE_X_MIN = 3366;
    public static final int TILE_Y_MIN = 1549;
    public static final int TILE_COLS = 10;
    public static final int TILE_ROWS = 8;
    public static final float TILE_PX = 256f;
    public static final float BITMAP_WIDTH = TILE_COLS * TILE_PX;   // 2560 logical px
    public static final float BITMAP_HEIGHT = TILE_ROWS * TILE_PX;  // 2048 logical px

    private static final double EARTH_RADIUS_KM = 6371.0;
    private static final double GCJ_A = 6378245.0;
    private static final double GCJ_EE = 0.00669342162296594323;

    public record GeoPoint(double latitude, double longitude) {}

    public record MapPin(String id, String name, String category, GeoPoint point, boolean major) {}

    public record MapLeg(List<GeoPoint> points, boolean carpoolTaxi, String mode, String label) {}

    public record ScreenPoint(float x, float y) {}

    public record PixelBounds(float minX, float maxX, float minY, float maxY) {
        public float centerX() {
            return (minX + maxX) * 0.5f;
        }

        public float centerY() {
            return (minY + maxY) * 0.5f;
        }

        public float width() {
            return Math.max(120f, maxX - minX);
        }

        public float height() {
            return Math.max(120f, maxY - minY);
        }

        public PixelBounds padded(float ratio) {
            float dx = Math.max(70f, (maxX - minX) * ratio);
            float dy = Math.max(70f, (maxY - minY) * ratio);
            return new PixelBounds(
                    Math.max(0f, minX - dx),
                    Math.min(BITMAP_WIDTH, maxX + dx),
                    Math.max(0f, minY - dy),
                    Math.min(BITMAP_HEIGHT, maxY + dy)
            );
        }
    }

    private static final Map<String, GeoPoint> COORDINATES = buildCoordinates();
    private static final GeoPoint ZHANGGUOZHUANG = new GeoPoint(39.8588, 116.1873);
    private static final GeoPoint QILIZHUANG = new GeoPoint(39.8676, 116.2943);
    private static final GeoPoint NATIONAL_LIBRARY = new GeoPoint(39.9432, 116.3252);
    private static final GeoPoint TIANANMEN_EAST = new GeoPoint(39.9078, 116.4072);

    private static Map<String, GeoPoint> buildCoordinates() {
        Map<String, GeoPoint> map = new LinkedHashMap<>();
        // Real WGS-84 coordinates verified pixel-aligned to Beijing offline street map
        map.put(Catalog.CAMPUS_ID, new GeoPoint(39.8112, 116.1038));  // 中央民族大学丰台校区
        map.put("garden", new GeoPoint(39.8768, 116.1820));           // 北京园博园
        map.put("liuliqiao", new GeoPoint(39.8803, 116.3029));        // 六里桥地铁站
        map.put("west", new GeoPoint(39.8949, 116.3215));             // 北京西站
        map.put("museum", new GeoPoint(39.8258, 116.2925));           // 北京汽车博物馆
        map.put("mall", new GeoPoint(39.7838, 116.3228));             // 荟聚购物中心
        map.put("fangshan-tianjie", new GeoPoint(39.7294, 116.1436)); // 房山天街
        map.put("books", new GeoPoint(39.8653, 116.4530));            // 首都图书馆
        map.put("summer-palace", new GeoPoint(39.9999, 116.2712));    // 颐和园北宫门
        map.put("palace-museum", new GeoPoint(39.9163, 116.3972));    // 故宫午门
        return Collections.unmodifiableMap(map);
    }

    private CampusMap() {}

    public static GeoPoint coordinateOf(String placeId) {
        return placeId == null ? null : COORDINATES.get(placeId);
    }

    public static List<MapPin> allPins() {
        List<MapPin> pins = new ArrayList<>();
        for (Catalog.Place place : Catalog.ridePlaces()) {
            GeoPoint point = COORDINATES.get(place.id());
            if (point == null) continue;
            boolean major = Catalog.CAMPUS_ID.equals(place.id())
                    || "west".equals(place.id())
                    || "garden".equals(place.id())
                    || "liuliqiao".equals(place.id())
                    || "summer-palace".equals(place.id())
                    || "palace-museum".equals(place.id());
            pins.add(new MapPin(place.id(), place.name(), place.category(), point, major));
        }
        return Collections.unmodifiableList(pins);
    }

    /** Standard WGS-84 to GCJ-02 offset so GPS & catalog points align with Chinese street tiles. */
    public static GeoPoint wgs84ToGcj02(GeoPoint wgs) {
        double lat = wgs.latitude();
        double lon = wgs.longitude();
        if (lon < 72.004 || lon > 137.8347 || lat < 0.8293 || lat > 55.8271) return wgs;
        double dLat = transformLat(lon - 105.0, lat - 35.0);
        double dLon = transformLon(lon - 105.0, lat - 35.0);
        double radLat = Math.toRadians(lat);
        double magic = Math.sin(radLat);
        magic = 1.0 - GCJ_EE * magic * magic;
        double sqrtMagic = Math.sqrt(magic);
        dLat = (dLat * 180.0) / ((GCJ_A * (1.0 - GCJ_EE)) / (magic * sqrtMagic) * Math.PI);
        dLon = (dLon * 180.0) / (GCJ_A / sqrtMagic * Math.cos(radLat) * Math.PI);
        return new GeoPoint(lat + dLat, lon + dLon);
    }

    private static double transformLat(double x, double y) {
        double r = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x));
        r += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0;
        r += (20.0 * Math.sin(y * Math.PI) + 40.0 * Math.sin(y / 3.0 * Math.PI)) * 2.0 / 3.0;
        r += (160.0 * Math.sin(y / 12.0 * Math.PI) + 320.0 * Math.sin(y * Math.PI / 30.0)) * 2.0 / 3.0;
        return r;
    }

    private static double transformLon(double x, double y) {
        double r = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x));
        r += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0;
        r += (20.0 * Math.sin(x * Math.PI) + 40.0 * Math.sin(x / 3.0 * Math.PI)) * 2.0 / 3.0;
        r += (150.0 * Math.sin(x / 12.0 * Math.PI) + 300.0 * Math.sin(x / 30.0 * Math.PI)) * 2.0 / 3.0;
        return r;
    }

    /** Maps a WGS-84 coordinate to exact pixel coordinates on assets/beijing_offline_map.jpg. */
    public static ScreenPoint toMapPixel(GeoPoint wgsPoint) {
        GeoPoint gcj = wgs84ToGcj02(wgsPoint);
        double n = 1 << MAP_ZOOM;
        double tx = (gcj.longitude() + 180.0) / 360.0 * n;
        double rad = Math.toRadians(gcj.latitude());
        double ty = (1.0 - Math.log(Math.tan(rad) + 1.0 / Math.cos(rad)) / Math.PI) / 2.0 * n;
        return new ScreenPoint((float) ((tx - TILE_X_MIN) * TILE_PX), (float) ((ty - TILE_Y_MIN) * TILE_PX));
    }

    /** Inverse Web Mercator + GCJ-02->WGS-84: converts a tapped bitmap pixel back to a real WGS-84 GeoPoint. */
    public static GeoPoint fromMapPixel(float bitmapX, float bitmapY) {
        double n = 1 << MAP_ZOOM;
        double tx = TILE_X_MIN + (bitmapX / TILE_PX);
        double ty = TILE_Y_MIN + (bitmapY / TILE_PX);
        double gcjLon = tx / n * 360.0 - 180.0;
        double latRad = Math.atan(Math.sinh(Math.PI * (1.0 - 2.0 * ty / n)));
        double gcjLat = Math.toDegrees(latRad);
        return gcj02ToWgs84(new GeoPoint(gcjLat, gcjLon));
    }

    /** Two-step fixed-point inverse of wgs84ToGcj02 (sub-meter accuracy). */
    public static GeoPoint gcj02ToWgs84(GeoPoint gcj) {
        GeoPoint est = gcj;
        for (int i = 0; i < 2; i++) {
            GeoPoint mapped = wgs84ToGcj02(est);
            est = new GeoPoint(
                    est.latitude() + (gcj.latitude() - mapped.latitude()),
                    est.longitude() + (gcj.longitude() - mapped.longitude()));
        }
        return est;
    }

    public static boolean isInsideOfflineMap(GeoPoint wgsPoint) {
        if (wgsPoint == null) return false;
        ScreenPoint px = toMapPixel(wgsPoint);
        return px.x() >= 0f && px.x() <= BITMAP_WIDTH && px.y() >= 0f && px.y() <= BITMAP_HEIGHT;
    }

    /** Builds a tight neighborhood bounding box centered around a shared pin (great for chat map bubbles). */
    public static PixelBounds neighborhoodBounds(GeoPoint center, float halfSpanPx) {
        if (center == null || !isInsideOfflineMap(center)) return defaultPixelBounds();
        ScreenPoint px = toMapPixel(center);
        return new PixelBounds(
                Math.max(0f, px.x() - halfSpanPx),
                Math.min(BITMAP_WIDTH, px.x() + halfSpanPx),
                Math.max(0f, px.y() - halfSpanPx * 0.7f),
                Math.min(BITMAP_HEIGHT, px.y() + halfSpanPx * 0.7f)
        );
    }

    public static PixelBounds defaultPixelBounds() {
        return pixelBoundsFor(new ArrayList<>(COORDINATES.values()), 0.12f);
    }

    public static PixelBounds pixelBoundsFor(List<GeoPoint> focusPoints, float padRatio) {
        if (focusPoints == null || focusPoints.isEmpty()) return defaultPixelBounds();
        float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (GeoPoint p : focusPoints) {
            if (p == null) continue;
            ScreenPoint px = toMapPixel(p);
            minX = Math.min(minX, px.x());
            maxX = Math.max(maxX, px.x());
            minY = Math.min(minY, px.y());
            maxY = Math.max(maxY, px.y());
        }
        if (minX == Float.POSITIVE_INFINITY) return defaultPixelBounds();
        return new PixelBounds(minX, maxX, minY, maxY).padded(padRatio);
    }

    /** Haversine great-circle distance in kilometers. */
    public static double distanceKm(GeoPoint a, GeoPoint b) {
        if (a == null || b == null) return 0.0;
        double dLat = Math.toRadians(b.latitude() - a.latitude());
        double dLon = Math.toRadians(b.longitude() - a.longitude());
        double lat1 = Math.toRadians(a.latitude());
        double lat2 = Math.toRadians(b.latitude());
        double sinLat = Math.sin(dLat / 2.0);
        double sinLon = Math.sin(dLon / 2.0);
        double h = sinLat * sinLat + Math.cos(lat1) * Math.cos(lat2) * sinLon * sinLon;
        return 2.0 * EARTH_RADIUS_KM * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }

    public static String formatDistance(GeoPoint a, GeoPoint b) {
        double km = distanceKm(a, b);
        if (km < 1.0) return String.format(Locale.CHINA, "约 %d 米", Math.round(km * 1000.0));
        return String.format(Locale.CHINA, "直线约 %.1f km", km);
    }

    /** Builds visual route legs distinguishing carpool taxi segments from public transit segments. */
    public static List<MapLeg> routeLegs(Catalog.Route route) {
        if (route == null) return Collections.emptyList();
        GeoPoint origin = coordinateOf(route.originId());
        GeoPoint dest = coordinateOf(route.placeId());
        if (origin == null || dest == null) return Collections.emptyList();

        List<MapLeg> legs = new ArrayList<>();
        String id = route.id();
        if (id.startsWith("west-transfer")) {
            GeoPoint hub = coordinateOf("liuliqiao");
            boolean outbound = !id.endsWith("-return");
            if (outbound) {
                legs.add(new MapLeg(Arrays.asList(origin, ZHANGGUOZHUANG, QILIZHUANG, hub),
                        false, "地铁", "丰台校区 → 六里桥地铁站"));
                legs.add(new MapLeg(Arrays.asList(hub, dest),
                        true, "打车", "六里桥地铁站 → 北京西站（拼车段）"));
            } else {
                legs.add(new MapLeg(Arrays.asList(origin, hub),
                        true, "打车", "北京西站 → 六里桥地铁站（拼车段）"));
                legs.add(new MapLeg(Arrays.asList(hub, QILIZHUANG, ZHANGGUOZHUANG, dest),
                        false, "地铁", "六里桥地铁站 → 丰台校区"));
            }
            return legs;
        }
        if (id.startsWith("summer-palace-transit")) {
            boolean outbound = !id.endsWith("-return");
            List<GeoPoint> path = outbound
                    ? Arrays.asList(origin, ZHANGGUOZHUANG, QILIZHUANG, NATIONAL_LIBRARY, dest)
                    : Arrays.asList(origin, NATIONAL_LIBRARY, QILIZHUANG, ZHANGGUOZHUANG, dest);
            legs.add(new MapLeg(path, false, "接驳 + 地铁", route.name()));
            return legs;
        }
        if (id.startsWith("palace-museum-transit")) {
            boolean outbound = !id.endsWith("-return");
            List<GeoPoint> path = outbound
                    ? Arrays.asList(origin, ZHANGGUOZHUANG, QILIZHUANG, TIANANMEN_EAST, dest)
                    : Arrays.asList(origin, TIANANMEN_EAST, QILIZHUANG, ZHANGGUOZHUANG, dest);
            legs.add(new MapLeg(path, false, "接驳 + 地铁", route.name()));
            return legs;
        }

        boolean taxiRoute = route.carpoolLink() != null;
        if (!taxiRoute && (id.startsWith("garden-") || id.startsWith("west-"))) {
            GeoPoint mid = id.startsWith("garden-") ? ZHANGGUOZHUANG : QILIZHUANG;
            legs.add(new MapLeg(Arrays.asList(origin, mid, dest), false, route.name(), route.name()));
            return legs;
        }
        legs.add(new MapLeg(Arrays.asList(origin, dest), taxiRoute, route.name(), route.name()));
        return legs;
    }

    public static List<MapLeg> directRideLegs(String originId, String placeId) {
        GeoPoint origin = coordinateOf(originId);
        GeoPoint dest = coordinateOf(placeId);
        if (origin == null || dest == null) return Collections.emptyList();
        return Collections.singletonList(new MapLeg(Arrays.asList(origin, dest), true, "拼车",
                Catalog.ridePlace(originId).name() + " → " + Catalog.ridePlace(placeId).name()));
    }

    /** Finds the closest landmark pin within hitRadiusPx of a touch point, or null if none. */
    public static MapPin findNearestPin(float touchX, float touchY, Map<String, ScreenPoint> projected,
                                        float hitRadiusPx) {
        MapPin best = null;
        double bestDistSq = hitRadiusPx * hitRadiusPx;
        for (MapPin pin : allPins()) {
            ScreenPoint sp = projected.get(pin.id());
            if (sp == null) continue;
            double dx = touchX - sp.x();
            double dy = touchY - sp.y();
            double distSq = dx * dx + dy * dy;
            if (distSq <= bestDistSq) {
                bestDistSq = distSq;
                best = pin;
            }
        }
        return best;
    }
}
