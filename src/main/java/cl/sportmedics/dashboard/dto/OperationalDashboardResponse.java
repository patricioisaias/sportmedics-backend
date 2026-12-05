package cl.sportmedics.dashboard.dto;

import java.time.LocalDate;

public record OperationalDashboardResponse(
        LocalDate date,
        long totalStudents,
        long activeStudents,
        long activeMemberships,
        long expiredMemberships,
        long expiringIn7Days,
        long membershipsWithPendingBalanceCount,
        long todayRegisteredAttendances,
        boolean attendancesArePartial,
        String attendanceNote
) {
}
