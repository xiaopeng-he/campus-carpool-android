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

    @Test public void invalidOrPartialSelectionDoesNotPrefill() {
        assertNull(RideRouteLink.fromSelection("fengtai", null));
        assertNull(RideRouteLink.fromSelection(null, "garden"));
        assertNull(RideRouteLink.fromSelection("fengtai", "fengtai"));
        assertNull(RideRouteLink.fromSelection("丰台校区", "garden"));
        assertThrows(RuleViolation.class, () -> new RideRouteLink("fengtai", "unknown"));
    }
}
