package dev.cbc.region.util;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

public final class TimeUtil {
    public static Duration untilUtc(String scheduleUtc) {
        if (scheduleUtc == null || scheduleUtc.isEmpty()) return null;
        try {
            // Try ISO instant first
            Instant t = Instant.parse(scheduleUtc);
            Instant now = Instant.now();
            if (t.isBefore(now)) return null;
            return Duration.between(now, t);
        } catch (Exception ignored) { }
        return null;
    }

    public static String formatRemaining(Duration d) {
        if (d == null) return null;
        long total = d.getSeconds();
        if (total < 0) return null;
        long days = total / 86400; total %= 86400;
        long hours = total / 3600; total %= 3600;
        long mins = total / 60; long secs = total % 60;
        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0 || days > 0) sb.append(hours).append("h ");
        if (mins > 0 || hours > 0 || days > 0) sb.append(mins).append("m ");
        sb.append(secs).append("s");
        return sb.toString().trim();
    }

    public static String nowIso() { return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(); }
}
