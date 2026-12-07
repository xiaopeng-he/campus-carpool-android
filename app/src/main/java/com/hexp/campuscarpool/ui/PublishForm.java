package com.hexp.campuscarpool.ui;

import com.hexp.campuscarpool.domain.TripTime;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;

final class PublishForm {
    enum Field { ORIGIN, DESTINATION, DATE, EARLIEST, LATEST, MEETING, SEATS }

    static final class Invalid extends IllegalArgumentException {
        final Field field;

        Invalid(Field field, String message) {
            super(message);
            this.field = field;
        }
    }

    record Values(String originId, String placeId, long departureAt, long latestDepartureAt,
                  String meetingPoint, int capacity) {}

    private PublishForm() {}

    static Values read(String origin, String destination, String date, String earliest, String latest,
                       String meeting, String seats, long now) {
        if (origin == null) throw new Invalid(Field.ORIGIN, "请选择出发地。");
        if (destination == null) throw new Invalid(Field.DESTINATION, "请选择目的地。");
        if (origin.equals(destination)) throw new Invalid(Field.DESTINATION, "目的地不能和出发地相同。");
        LocalDate day = parseDate(date.trim());
        long start = TripTime.instant(day.atTime(parseTime(earliest.trim(), Field.EARLIEST, "最早")));
        long end = TripTime.instant(day.atTime(parseTime(latest.trim(), Field.LATEST, "最晚")));
        if (start <= now) throw new Invalid(Field.EARLIEST, "最早出发时间必须晚于当前时间。");
        if (end < start) throw new Invalid(Field.LATEST, "最晚出发时间不能早于最早出发时间。");
        String point = meeting.trim();
        if (point.isEmpty() || point.codePointCount(0, point.length()) > 60) {
            throw new Invalid(Field.MEETING, "请输入 1 至 60 字的集合点。");
        }
        String count = seats.trim();
        if (!count.matches("[1-3]")) throw new Invalid(Field.SEATS, "请输入 1 至 3 之间的整数。");
        return new Values(origin, destination, start, end, point, Integer.parseInt(count));
    }

    private static LocalDate parseDate(String value) {
        if (value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            try {
                LocalDate date = LocalDate.parse(value);
                if (date.getYear() > 0) return date;
            } catch (DateTimeParseException ignored) {
            }
        }
        throw new Invalid(Field.DATE, "请输入有效的日期，格式为 yyyy-MM-dd。");
    }

    private static LocalTime parseTime(String value, Field field, String label) {
        if (value.matches("[0-9]{2}:[0-9]{2}")) {
            try {
                return LocalTime.parse(value);
            } catch (DateTimeParseException ignored) {
            }
        }
        throw new Invalid(field, "请输入有效的" + label + "出发时间，使用 24 小时制 HH:mm。");
    }
}
