package com.hrms;

import com.hrms.common.AttendanceMetrics;
import com.hrms.domain.attendance.AttendanceRecord;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class AttendanceMetricsTest {
    @Test void approvedLeaveIsExcludedAndLateEarlyFieldCountAsPresent() {
        var records = List.of("NORMAL", "LATE", "EARLY", "FIELD", "ABSENT", "LEAVE").stream().map(status -> {
            AttendanceRecord record = new AttendanceRecord(); record.setStatus(status); return record;
        }).toList();
        assertThat(AttendanceMetrics.rate(records)).isEqualTo(80.0);
    }
    @Test void missingOrUnknownRecordsDoNotReportPerfectAttendance() {
        assertThat(AttendanceMetrics.rate(List.of())).isZero();
        assertThat(AttendanceMetrics.rate(List.of(new AttendanceRecord()))).isZero();
    }
    @Test void percentagesUseOneDecimalPlace() {
        assertThat(AttendanceMetrics.rate(2, 1)).isEqualTo(66.7);
    }
}
