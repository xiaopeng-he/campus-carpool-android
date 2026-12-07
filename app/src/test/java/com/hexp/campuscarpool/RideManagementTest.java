package com.hexp.campuscarpool;

import com.hexp.campuscarpool.domain.Catalog;
import com.hexp.campuscarpool.domain.RidePreferences;
import com.hexp.campuscarpool.domain.TripRecords.Application;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripRecords.Status;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RideManagementTest {
    @Test public void cancellationUsesLatestTimeAndStrictBoundary() {
        Ride range = new Ride(1, 2, "a", Catalog.CAMPUS_ID, "west", 100, 200, "校门", 2, 0, RidePreferences.NONE, false, 0, false);
        assertTrue(range.canCancel(150));
        assertFalse(range.canCancel(200));
        assertEquals("招募中", range.label(150));
        assertEquals("已出发", range.label(200));
    }

    @Test public void cancelledRideOverridesAllApplicationLabelsAndFullState() {
        Ride cancelled = new Ride(1, 2, "a", Catalog.CAMPUS_ID, "west", 100, 200, "校门", 1, 1, RidePreferences.NONE, false, 0, true);
        assertFalse(cancelled.canCancel(50));
        assertEquals("已取消", cancelled.label(50));
        assertEquals("已取消", cancelled.label(300));
        for (Status status : Status.values()) {
            assertEquals("已取消", cancelled.applicationLabel(new Application(3, 1, "b", 1, status)));
        }
        assertEquals(0, cancelled.remaining());
    }

    @Test public void oldConstructorAndWithdrawnLabelRemainCompatible() {
        Ride old = new Ride(1, 2, "a", "west", 100, "校门", 3, 1);
        assertEquals(100, old.latestDepartureAt());
        assertFalse(old.cancelled());
        assertEquals(2, old.remaining());
        assertEquals("已撤回", old.applicationLabel(new Application(3, 1, "b", 1, Status.WITHDRAWN)));
    }
}
