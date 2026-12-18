package com.hexp.campuscarpool.domain;

import com.hexp.campuscarpool.data.CarpoolStore;
import com.hexp.campuscarpool.domain.TripRecords.Application;
import com.hexp.campuscarpool.domain.TripRecords.ApplicationUpdate;
import com.hexp.campuscarpool.domain.TripRecords.AppliedRide;
import com.hexp.campuscarpool.domain.TripRecords.Plan;
import com.hexp.campuscarpool.domain.TripRecords.Ride;
import com.hexp.campuscarpool.domain.TripRecords.Status;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class CarpoolService {
    private final CarpoolStore store;
    private final String userId;
    private final Clock clock;

    public CarpoolService(CarpoolStore store, String userId, Clock clock) {
        if (userId == null || userId.isEmpty()) throw new RuleViolation("请先登录。");
        this.store = store;
        this.userId = userId;
        this.clock = clock;
    }

    public CommunityService community() {
        return new CommunityService(store, userId, clock);
    }

    public long savePlan(String routeId, int partySize, long departureAt) {
        requireFuture(departureAt);
        if (partySize < 1 || partySize > 4) throw new RuleViolation("出行人数须为 1 至 4 人。");
        Catalog.Route route = Catalog.route(routeId);
        return store.insertPlan(new Plan(0, userId, route.placeId(), route.id(), route.name(), partySize,
                departureAt, route.minutes(), route.quote(partySize), route.quoteDetails(partySize), 0));
    }

    public List<Plan> listMyPlans() {
        return store.plansForUser(userId);
    }

    public Plan getMyPlan(long planId) {
        Plan plan = store.planForUser(planId, userId);
        if (plan == null) throw new RuleViolation("此计划不存在或不属于当前账号。");
        return plan;
    }

    public long publishRide(long planId, long departureAt, String meetingPoint, int capacity) {
        return publishRide(planId, departureAt, departureAt, meetingPoint, capacity);
    }

    public long publishRide(long planId, long departureAt, long latestDepartureAt,
                            String meetingPoint, int capacity) {
        validateDepartureWindow(departureAt, latestDepartureAt);
        String meeting = validateRecruitment(meetingPoint, capacity);
        return store.transaction(() -> {
            requireFuture(departureAt);
            Plan plan = getMyPlan(planId);
            if (plan.rideId() != 0) throw new RuleViolation("这份计划已经发布拼车。");
            RideRouteLink link = Catalog.route(plan.routeId()).carpoolLink();
            if (link == null) {
                throw new RuleViolation("这条路线没有可拼车的路段。");
            }
            return store.insertRide(planId, userId, link.originId(), link.placeId(),
                    departureAt, latestDepartureAt, meeting, capacity, RidePreferences.NONE);
        });
    }

    public long publishRide(String originId, String placeId, long departureAt, long latestDepartureAt,
                            String meetingPoint, int capacity) {
        return publishRide(originId, placeId, departureAt, latestDepartureAt, meetingPoint, capacity,
                RidePreferences.NONE);
    }

    public long publishRide(String originId, String placeId, long departureAt, long latestDepartureAt,
                            String meetingPoint, int capacity, RidePreferences preferences) {
        return publishRide(originId, placeId, departureAt, latestDepartureAt, meetingPoint, capacity,
                preferences, 0);
    }

    public long publishGroupRide(String originId, String placeId, long departureAt, long latestDepartureAt,
                                 String meetingPoint, int people, int occupied, RidePreferences preferences) {
        if (people < 1 || occupied < people || occupied >= Ride.PASSENGER_SEATS) {
            throw new RuleViolation("占座数须不少于同行人数，并至少留一个座位。");
        }
        return publishRide(originId, placeId, departureAt, latestDepartureAt, meetingPoint,
                Ride.PASSENGER_SEATS - occupied, preferences, people);
    }

    public long publishGroupRide(String originId, String placeId, long departureAt, long latestDepartureAt,
                                 String meetingPoint, int people, int occupied, RidePreferences preferences,
                                 String requestId) {
        return publishGroupRide(originId, placeId, departureAt, latestDepartureAt,
                meetingPoint, people, occupied, preferences);
    }

    private long publishRide(String originId, String placeId, long departureAt, long latestDepartureAt,
                             String meetingPoint, int capacity, RidePreferences preferences, int people) {
        Catalog.ridePlace(originId);
        Catalog.ridePlace(placeId);
        if (originId.equals(placeId)) throw new RuleViolation("出发地和目的地不能相同。");
        validateDepartureWindow(departureAt, latestDepartureAt);
        String meeting = validateRecruitment(meetingPoint, capacity);
        return store.transaction(() -> {
            requireFuture(departureAt);
            if (people > 0) {
                return store.insertGroupRide(userId, originId, placeId, departureAt, latestDepartureAt,
                        meeting, capacity, preferences, people);
            }
            return store.insertRide(0, userId, originId, placeId,
                    departureAt, latestDepartureAt, meeting, capacity, preferences);
        });
    }

    private static String validateRecruitment(String meetingPoint, int capacity) {
        String meeting = meetingPoint == null ? "" : meetingPoint.trim();
        if (meeting.isEmpty() || meeting.codePointCount(0, meeting.length()) > 60) {
            throw new RuleViolation("请输入 1 至 60 字的集合点。");
        }
        if (capacity < 1 || capacity > 3) throw new RuleViolation("招募人数须为 1 至 3 人。");
        return meeting;
    }

    public List<Ride> searchRides(String placeId, LocalDate date) {
        return searchRides(placeId, date, clock.millis());
    }

    public List<RideSearch.Match> searchMatchingRides(RideSearch.Criteria criteria) {
        long now = clock.millis();
        return RideSearch.match(searchRides(criteria.placeId(), criteria.date(), now), criteria, now);
    }

    private List<Ride> searchRides(String placeId, LocalDate date, long after) {
        Long start = date == null ? null : TripTime.instant(date.atStartOfDay());
        Long end = date == null ? null : TripTime.instant(date.plusDays(1).atStartOfDay());
        return store.upcomingRides(after, placeId, start, end);
    }

    /** Adds a local practice ride only if this demo account has no upcoming peer rides. */
    public void ensurePracticeRide() {
        String owner = switch (userId) {
            case "demo_a" -> "demo_b";
            case "demo_b" -> "demo_a";
            default -> null;
        };
        if (owner == null || hasPeerRide()) return;
        store.transaction(() -> {
            if (!hasPeerRide()) {
                LocalDate tomorrow = TripTime.local(clock.millis()).toLocalDate().plusDays(1);
                store.insertDemoRide(owner, TripTime.instant(tomorrow.atTime(9, 0)),
                        TripTime.instant(tomorrow.atTime(10, 0)),
                        new RidePreferences(RidePreferences.Window.CLOSED, RidePreferences.Air.ON,
                                RidePreferences.Luggage.SUITCASE, "赶火车，希望准时出发。"));
            }
            return null;
        });
    }

    private boolean hasPeerRide() {
        return searchRides(null, null).stream().anyMatch(ride -> !ride.ownerId().equals(userId));
    }

    public Ride getRide(long rideId) {
        Ride ride = store.ride(rideId);
        if (ride == null) throw new RuleViolation("拼车帖子不存在。");
        return ride;
    }

    public List<Ride> listMyRides() {
        return store.ridesForOwner(userId);
    }

    public Map<Long, Integer> pendingApplicationsForMyRides() {
        return store.pendingApplicationsForOwner(userId, clock.millis());
    }

    public List<ApplicationUpdate> applicationUpdates() {
        return store.applicationUpdates(userId, clock.millis());
    }

    public Application getMyApplication(long rideId) {
        return store.applicationForUser(rideId, userId);
    }

    public List<AppliedRide> listMyApplications() {
        List<AppliedRide> result = new ArrayList<>();
        for (Application application : store.applicationsForUser(userId)) {
            result.add(new AppliedRide(getRide(application.rideId()), application));
        }
        return result;
    }

    public List<Application> listRideApplications(long rideId) {
        requireOwner(getRide(rideId));
        return store.applicationsForRide(rideId);
    }

    public long apply(long rideId) {
        return store.transaction(() -> {
            Ride ride = getRide(rideId);
            if (userId.equals(ride.ownerId())) throw new RuleViolation("你是这条拼车的发起人。");
            requireUpcoming(ride);
            if (getMyApplication(rideId) != null) throw new RuleViolation("你已经申请过这条拼车。");
            requireSeat(ride);
            return store.insertApplication(rideId, userId, clock.millis());
        });
    }

    public void confirm(long applicationId) {
        store.transaction(() -> {
            Application application = store.application(applicationId);
            if (application == null) throw new RuleViolation("报名记录不存在。");
            Ride ride = getRide(application.rideId());
            requireOwner(ride);
            requireNotCancelled(ride);
            if (application.status() == Status.CONFIRMED) return null;
            requireUpcoming(ride);
            if (application.status() != Status.PENDING) throw new RuleViolation("这条申请已结束。");
            requireSeat(ride);
            store.confirmApplication(applicationId);
            if (ride.remaining() == 1) store.closePendingApplications(ride.id());
            return null;
        });
    }

    private static void validateDepartureWindow(long earliest, long latest) {
        if (latest < earliest || !TripTime.local(earliest).toLocalDate()
                .equals(TripTime.local(latest).toLocalDate())) {
            throw new RuleViolation("最早和最晚出发时间须在同一天，且最晚时间不能早于最早时间。");
        }
    }

    private void requireFuture(long time) {
        if (time <= clock.millis()) throw new RuleViolation("请选择未来的出发时间。");
    }

    private void requireUpcoming(Ride ride) {
        requireNotCancelled(ride);
        if (ride.latestDepartureAt() <= clock.millis()) throw new RuleViolation("这条拼车已到最晚出发时间。");
    }

    public void cancelRide(long rideId) {
        store.transaction(() -> {
            Ride ride = getRide(rideId);
            requireOwner(ride);
            if (ride.cancelled()) return null;
            requireUpcoming(ride);
            store.cancelRide(rideId);
            return null;
        });
    }

    public void withdrawApplication(long applicationId) {
        store.transaction(() -> {
            Application application = store.application(applicationId);
            if (application == null) throw new RuleViolation("报名记录不存在。");
            if (!userId.equals(application.applicantId())) {
                throw new RuleViolation("只能撤回自己的申请。");
            }
            requireNotCancelled(getRide(application.rideId()));
            if (application.status() == Status.WITHDRAWN) return null;
            if (application.status() != Status.PENDING) {
                throw new RuleViolation("只能撤回待确认的申请。");
            }
            // Pending applications never occupy seats; no seat counter is changed here.
            store.withdrawApplication(applicationId);
            return null;
        });
    }

    private void requireNotCancelled(Ride ride) {
        if (ride.cancelled()) throw new RuleViolation("这条拼车已取消。");
    }

    private void requireOwner(Ride ride) {
        if (!userId.equals(ride.ownerId())) throw new RuleViolation("只有发起人可以管理这条拼车。");
    }

    private static void requireSeat(Ride ride) {
        if (ride.remaining() == 0) throw new RuleViolation("这条拼车已满员。");
    }
}
