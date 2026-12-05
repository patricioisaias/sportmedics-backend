package cl.sportmedics.dashboard.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DashboardSummaryResponse(
        LocalDate fromDate,
        LocalDate toDate,
        long totalStudents,
        long activeStudents,
        long activeMemberships,
        long expiredMemberships,
        long expiringIn7Days,
        BigDecimal membershipRevenue,
        BigDecimal dailyPassRevenue,
        BigDecimal totalRevenue,
        long dailyPassesSoldCount,
        BigDecimal pendingBalance,
        long membershipsWithPendingBalanceCount,
        BigDecimal totalExpenses,
        BigDecimal administrativeResult,
        String administrativeResultNote,
        long registeredAttendancesCount,
        boolean attendancesArePartial,
        String attendanceNote
) {
}
