package com.hexp.campuscarpool.domain;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class TripTime {
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DISPLAY =
            DateTimeFormatter.ofPattern("M月d日 EEE HH:mm", Locale.SIMPLIFIED_CHINESE);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    private TripTime() {}

    public static long instant(LocalDateTime time) {
        return time.atZone(ZONE).toInstant().toEpochMilli();
    }

    public static LocalDateTime local(long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZONE);
    }

    public static String display(long epochMillis) {
        return local(epochMillis).format(DISPLAY);
    }

    public static String displayRange(long earliest, long latest) {
        return earliest == latest ? display(earliest) : display(earliest) + "–" + local(latest).format(CLOCK);
    }
}
