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
}
