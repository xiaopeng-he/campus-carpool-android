package com.hexp.campuscarpool.domain;

public final class TripRecords {
    private TripRecords() {}

    public enum Status {
        PENDING("待确认"), CONFIRMED("已确认"), NOT_SELECTED("未入选"), WITHDRAWN("已撤回");

        private final String label;
        Status(String label) { this.label = label; }
        public String label() { return label; }
    }

    public record Plan(long id, String userId, String placeId, String routeId, String routeName,
                       int partySize, long departureAt, int durationMinutes, int quoteCents,
                       String quoteDetails, long rideId) {}

    public record Ride(long id, long planId, String ownerId, String placeId, long departureAt,
                       String meetingPoint, int capacity, int confirmed,
                       long latestDepartureAt, boolean cancelled) {
        // Preserve source compatibility with the original single-time record.
        public Ride(long id, long planId, String ownerId, String placeId, long departureAt,
                    String meetingPoint, int capacity, int confirmed) {
            this(id, planId, ownerId, placeId, departureAt, meetingPoint, capacity, confirmed,
                    departureAt, false);
        }

        public int remaining() { return capacity - confirmed; }

        public boolean canCancel(long now) { return !cancelled && latestDepartureAt > now; }

        public String applicationLabel(Application application) {
            return cancelled ? "已取消" : application.status().label();
        }

        public String label(long now) {
            if (cancelled) return "已取消";
            if (latestDepartureAt <= now) return "已出发";
            return remaining() == 0 ? "已满" : "招募中";
        }
    }

    public record Application(long id, long rideId, String applicantId, long createdAt, Status status) {}

    public record AppliedRide(Ride ride, Application application) {}
}
