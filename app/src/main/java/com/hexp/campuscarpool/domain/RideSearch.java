package com.hexp.campuscarpool.domain;

import com.hexp.campuscarpool.domain.TripRecords.Ride;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class RideSearch {
    private RideSearch() {}

    public record Criteria(String originId, String placeId, LocalDate date,
                           LocalTime earliest, LocalTime latest, int seats) {
        public Criteria {
            if ((earliest == null) != (latest == null)
                    || (earliest != null && (date == null || earliest.isAfter(latest)))) {
                throw new IllegalArgumentException("请选择日期和有效的出发时段。");
            }
            if (seats < 1) throw new IllegalArgumentException("至少需要一个空位。");
        }
    }

    public record Match(Ride ride, long earliest, long latest) {}

    public static List<Match> match(List<Ride> rides, Criteria criteria, long now) {
        long requestedStart = criteria.earliest() == null ? Long.MIN_VALUE
                : TripTime.instant(criteria.date().atTime(criteria.earliest()));
        long requestedEnd = criteria.latest() == null ? Long.MAX_VALUE
                : TripTime.instant(criteria.date().atTime(criteria.latest()));

        List<Match> matches = new ArrayList<>();
        for (Ride ride : rides) {
            if (ride.cancelled() || ride.remaining() < criteria.seats()
                    || (criteria.originId() != null && !criteria.originId().equals(ride.originId()))
                    || (criteria.placeId() != null && !criteria.placeId().equals(ride.placeId()))
                    || (criteria.date() != null
                        && !criteria.date().equals(TripTime.local(ride.departureAt()).toLocalDate()))) {
                continue;
            }
            long earliest = Math.max(ride.departureAt(), requestedStart);
            long latest = Math.min(ride.latestDepartureAt(), requestedEnd);
            if (earliest <= latest && latest > now) matches.add(new Match(ride, earliest, latest));
        }
        matches.sort(Comparator.comparingLong(Match::earliest).thenComparingLong(match -> match.ride().id()));
        return matches;
    }
}
