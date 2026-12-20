package com.hexp.campuscarpool.domain;

import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class CampusMapTest {
    @Test
    public void everyRidePlaceMapsInsideOfflineBitmap() {
        List<Catalog.Place> places = Catalog.ridePlaces();
        assertEquals(10, places.size());
        for (Catalog.Place place : places) {
            CampusMap.GeoPoint pt = CampusMap.coordinateOf(place.id());
            assertNotNull("Missing coordinate for " + place.id(), pt);
            CampusMap.ScreenPoint px = CampusMap.toMapPixel(pt);
            assertTrue("X out of bounds for " + place.id() + ": " + px.x(),
                    px.x() > 0f && px.x() < CampusMap.BITMAP_WIDTH);
            assertTrue("Y out of bounds for " + place.id() + ": " + px.y(),
                    px.y() > 0f && px.y() < CampusMap.BITMAP_HEIGHT);
        }
    }

    @Test
    public void haversineDistanceMatchesBeijingGeography() {
        CampusMap.GeoPoint campus = CampusMap.coordinateOf(Catalog.CAMPUS_ID);
        CampusMap.GeoPoint garden = CampusMap.coordinateOf("garden");
        CampusMap.GeoPoint west = CampusMap.coordinateOf("west");
        double toGarden = CampusMap.distanceKm(campus, garden);
        double toWest = CampusMap.distanceKm(campus, west);
        assertTrue("Campus to Garden Expo should be ~9-11 km, got " + toGarden, toGarden > 7.5 && toGarden < 12.5);
        assertTrue("Campus to Beijing West should be ~18-23 km, got " + toWest, toWest > 15.0 && toWest < 24.0);
    }

    @Test
    public void webMercatorOrientationIsNorthUpAndEastRight() {
        CampusMap.ScreenPoint campus = CampusMap.toMapPixel(CampusMap.coordinateOf(Catalog.CAMPUS_ID));
        CampusMap.ScreenPoint summerPalace = CampusMap.toMapPixel(CampusMap.coordinateOf("summer-palace"));
        CampusMap.ScreenPoint books = CampusMap.toMapPixel(CampusMap.coordinateOf("books"));

        assertTrue("Summer Palace is north of campus (smaller Y)", summerPalace.y() < campus.y());
        assertTrue("Capital Library is east of campus (larger X)", books.x() > campus.x());
    }

    @Test
    public void westTransferRoundTripSplitsTransitAndCarpoolLegs() {
        Catalog.Route outbound = Catalog.route("west-transfer");
        List<CampusMap.MapLeg> outLegs = CampusMap.routeLegs(outbound);
        assertEquals(2, outLegs.size());
        assertFalse(outLegs.get(0).carpoolTaxi());
        assertTrue(outLegs.get(1).carpoolTaxi());

        Catalog.Route ret = Catalog.route("west-transfer-return");
        List<CampusMap.MapLeg> retLegs = CampusMap.routeLegs(ret);
        assertEquals(2, retLegs.size());
        assertTrue(retLegs.get(0).carpoolTaxi());
        assertFalse(retLegs.get(1).carpoolTaxi());
    }

    @Test
    public void hitTestSelectsNearestLandmarkWithinRadius() {
        Map<String, CampusMap.ScreenPoint> projected = new HashMap<>();
        for (CampusMap.MapPin pin : CampusMap.allPins()) {
            projected.put(pin.id(), CampusMap.toMapPixel(pin.point()));
        }
        CampusMap.ScreenPoint gardenPt = projected.get("garden");
        CampusMap.MapPin hit = CampusMap.findNearestPin(gardenPt.x() + 5f, gardenPt.y() - 4f, projected, 24f);
        assertNotNull(hit);
        assertEquals("garden", hit.id());
        assertNull(CampusMap.findNearestPin(0f, 0f, projected, 10f));
    }

    @Test
    public void inversePixelProjectionRoundTripsAccurately() {
        CampusMap.GeoPoint original = CampusMap.coordinateOf(Catalog.CAMPUS_ID);
        CampusMap.ScreenPoint px = CampusMap.toMapPixel(original);
        CampusMap.GeoPoint roundTrip = CampusMap.fromMapPixel(px.x(), px.y());
        assertTrue("Lat delta too large", Math.abs(original.latitude() - roundTrip.latitude()) < 0.0002);
        assertTrue("Lon delta too large", Math.abs(original.longitude() - roundTrip.longitude()) < 0.0002);
        assertTrue(CampusMap.isInsideOfflineMap(original));
        assertFalse(CampusMap.isInsideOfflineMap(new CampusMap.GeoPoint(37.422, -122.084)));
    }
}
