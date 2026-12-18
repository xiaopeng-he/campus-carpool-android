package com.hexp.campuscarpool.domain;

import org.junit.Test;

import static org.junit.Assert.*;

public final class RideRouteLinkTest {
    @Test public void unifiedCatalogIdsArePreserved() {
        RideRouteLink link = new RideRouteLink("fengtai", "garden");
        assertEquals("fengtai", link.originId());
        assertEquals("garden", link.placeId());
        assertEquals("北京园博园", Catalog.ridePlace(link.placeId()).name());
    }

    @Test public void mixedRouteLinksOnlyItsTaxiSegment() {
        Catalog.Route mixed = Catalog.route("west-transfer");
        assertNull(mixed.segments().get(0).carpoolLink());
        assertEquals(new RideRouteLink("liuliqiao", "west"), mixed.carpoolLink());
        assertEquals("六里桥地铁站", Catalog.ridePlace(mixed.carpoolLink().originId()).name());
        assertEquals(1600, mixed.quote(3));
        assertNull(Catalog.route("west-transit").carpoolLink());
        assertEquals(new RideRouteLink("fengtai", "garden"), Catalog.route("garden-taxi").carpoolLink());
    }

    @Test public void invalidOrPartialSelectionDoesNotPrefill() {
        assertNull(RideRouteLink.fromSelection("fengtai", null));
        assertNull(RideRouteLink.fromSelection(null, "garden"));
        assertNull(RideRouteLink.fromSelection("fengtai", "fengtai"));
        assertNull(RideRouteLink.fromSelection("丰台校区", "garden"));
        assertThrows(RuleViolation.class, () -> new RideRouteLink("fengtai", "unknown"));
    }

    @Test public void eachPopularPlaceHasRoutesInBothDirections() {
        for (Catalog.Place place : Catalog.places()) {
            var outbound = Catalog.getRoutes(Catalog.CAMPUS_ID, place.id());
            var inbound = Catalog.getRoutes(place.id(), Catalog.CAMPUS_ID);
            assertFalse(outbound.isEmpty());
            assertEquals(outbound.size(), inbound.size());
            for (Catalog.Route route : outbound) {
                Catalog.Route returnRoute = Catalog.route(route.id() + "-return");
                assertTrue(inbound.contains(returnRoute));
                assertEquals(route.minutes(), returnRoute.minutes());
                assertEquals(route.quote(3), returnRoute.quote(3));
            }
        }
        assertTrue(Catalog.getRoutes("west", "garden").isEmpty());
        assertTrue(Catalog.getRoutes("west", "west").isEmpty());
        assertTrue(Catalog.getRoutes("west", null).isEmpty());
    }

    @Test public void westStationReturnReversesTheSegmentsAndOnlyLinksTheTaxiLeg() {
        Catalog.Route route = Catalog.route("west-transfer-return");
        assertEquals("west", route.originId());
        assertEquals(Catalog.CAMPUS_ID, route.placeId());
        assertEquals("打车 + 地铁", route.name());
        assertEquals("北京西站 → 六里桥地铁站", route.segments().get(0).description());
        assertEquals("六里桥地铁站 → 丰台校区", route.segments().get(1).description());
        assertEquals(new RideRouteLink("west", "liuliqiao"), route.carpoolLink());
        assertNull(route.segments().get(1).carpoolLink());
    }
}
