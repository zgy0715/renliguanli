package com.hrms.common;

import com.hrms.domain.attendance.AttendanceRecord;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Set;

public final class AttendanceMetrics {
    private static final Set<String> PRESENT = Set.of("NORMAL", "LATE", "EARLY", "FIELD");
    private AttendanceMetrics() {}

    public static double rate(Collection<AttendanceRecord> records) {
        long present = records.stream().filter(r -> PRESENT.contains(r.getStatus() == null ? "" : r.getStatus())).count();
        long absent = records.stream().filter(r -> "ABSENT".equals(r.getStatus())).count();
        return rate(present, absent);
    }

    public static double rate(long present, long absent) {
        long total = present + absent;
        return total == 0 ? 0 : BigDecimal.valueOf(present * 100.0 / total)
                .setScale(1, RoundingMode.HALF_UP).doubleValue();
    }
}
