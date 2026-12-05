package cl.sportmedics.dashboard.service;

import cl.sportmedics.attendance.repository.AttendanceRepository;
import cl.sportmedics.common.enums.ExpenseCategory;
import cl.sportmedics.common.enums.PaymentMethod;
import cl.sportmedics.common.enums.PaymentType;
import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.common.exception.BusinessRuleException;
import cl.sportmedics.dashboard.dto.DashboardSummaryResponse;
import cl.sportmedics.dashboard.dto.OperationalDashboardResponse;
import cl.sportmedics.dashboard.dto.RevenueByTypeResponse;
import cl.sportmedics.dashboard.dto.RevenuePointResponse;
import cl.sportmedics.expense.repository.ExpenseRepository;
import cl.sportmedics.membership.repository.MembershipRepository;
import cl.sportmedics.payment.repository.PaymentRepository;
import cl.sportmedics.student.repository.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class DashboardService {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final long MAX_DAILY_SERIES_DAYS = 366;
    private static final String ADMIN_RESULT_NOTE =
            "Resultado administrativo simple (ingresos efectivamente recibidos menos gastos registrados); no constituye utilidad contable ni tributaria.";
    private static final String ATTENDANCE_PARTIAL_NOTE =
            "Registro opcional y parcial de visitas; no representa el total real de entradas al gimnasio.";

    private final StudentRepository studentRepository;
    private final MembershipRepository membershipRepository;
    private final PaymentRepository paymentRepository;
    private final ExpenseRepository expenseRepository;
    private final AttendanceRepository attendanceRepository;
    private final Clock clock;

    public DashboardService(
            StudentRepository studentRepository,
            MembershipRepository membershipRepository,
            PaymentRepository paymentRepository,
            ExpenseRepository expenseRepository,
            AttendanceRepository attendanceRepository,
            Clock clock
    ) {
        this.studentRepository = studentRepository;
        this.membershipRepository = membershipRepository;
        this.paymentRepository = paymentRepository;
        this.expenseRepository = expenseRepository;
        this.attendanceRepository = attendanceRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public OperationalDashboardResponse getOperationalDashboard() {
        LocalDate today = LocalDate.now(clock);
        long totalStudents = studentRepository.count();
        long activeStudents = studentRepository.countByStatus(StudentStatus.ACTIVE);
        long activeMemberships = membershipRepository.countEffectiveActive(today);
        long expiredMemberships = membershipRepository.countEffectiveExpired(today);
        long expiringIn7Days = membershipRepository.countExpiringBetween(today, today.plusDays(7));
        PendingSummary pending = readPendingBalances();
        long todayAttendances = attendanceRepository.countByAttendedAtGreaterThanEqualAndAttendedAtLessThan(
                today.atStartOfDay(),
                today.plusDays(1).atStartOfDay()
        );

        return new OperationalDashboardResponse(
                today,
                totalStudents,
                activeStudents,
                activeMemberships,
                expiredMemberships,
                expiringIn7Days,
                pending.count(),
                todayAttendances,
                true,
                ATTENDANCE_PARTIAL_NOTE
        );
    }

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getSummary(LocalDate fromDate, LocalDate toDate) {
        DateRange range = resolveRange(fromDate, toDate);
        LocalDate today = LocalDate.now(clock);
        LocalDateTime fromDateTime = range.from().atStartOfDay();
        LocalDateTime toDateTimeExclusive = range.to().plusDays(1).atStartOfDay();

        long totalStudents = studentRepository.count();
        long activeStudents = studentRepository.countByStatus(StudentStatus.ACTIVE);
        long activeMemberships = membershipRepository.countEffectiveActive(today);
        long expiredMemberships = membershipRepository.countEffectiveExpired(today);
        long expiringIn7Days = membershipRepository.countExpiringBetween(today, today.plusDays(7));

        BigDecimal membershipRevenue = ZERO;
        BigDecimal dailyPassRevenue = ZERO;
        long dailyPassesSoldCount = 0L;

        for (Object[] row : paymentRepository.summarizeValidByTypeBetween(fromDateTime, toDateTimeExclusive)) {
            PaymentType type = (PaymentType) row[0];
            BigDecimal amount = toMoney(row[1]);
            long count = ((Number) row[2]).longValue();
            if (type == PaymentType.MEMBERSHIP) {
                membershipRevenue = amount;
            } else if (type == PaymentType.DAILY_PASS) {
                dailyPassRevenue = amount;
                dailyPassesSoldCount = count;
            }
        }

        BigDecimal totalRevenue = membershipRevenue.add(dailyPassRevenue).setScale(2, RoundingMode.HALF_UP);
        PendingSummary pending = readPendingBalances();
        BigDecimal totalExpenses = toMoney(expenseRepository.sumAmountBetween(range.from(), range.to()));
        BigDecimal administrativeResult = totalRevenue.subtract(totalExpenses).setScale(2, RoundingMode.HALF_UP);
        long attendancesCount = attendanceRepository.countByAttendedAtGreaterThanEqualAndAttendedAtLessThan(
                fromDateTime,
                toDateTimeExclusive
        );

        return new DashboardSummaryResponse(
                range.from(),
                range.to(),
                totalStudents,
                activeStudents,
                activeMemberships,
                expiredMemberships,
                expiringIn7Days,
                membershipRevenue,
                dailyPassRevenue,
                totalRevenue,
                dailyPassesSoldCount,
                pending.totalBalance(),
                pending.count(),
                totalExpenses,
                administrativeResult,
                ADMIN_RESULT_NOTE,
                attendancesCount,
                true,
                ATTENDANCE_PARTIAL_NOTE
        );
    }

    @Transactional(readOnly = true)
    public List<RevenuePointResponse> getDailyRevenue(LocalDate fromDate, LocalDate toDate) {
        DateRange range = resolveRange(fromDate, toDate);
        long totalDays = ChronoUnit.DAYS.between(range.from(), range.to()) + 1;
        if (totalDays > MAX_DAILY_SERIES_DAYS) {
            throw new BusinessRuleException(
                    "El rango máximo para la serie diaria es de " + MAX_DAILY_SERIES_DAYS + " días"
            );
        }

        LocalDateTime fromDateTime = range.from().atStartOfDay();
        LocalDateTime toDateTimeExclusive = range.to().plusDays(1).atStartOfDay();

        Map<LocalDate, BigDecimal> membershipByDay = new HashMap<>();
        Map<LocalDate, BigDecimal> dailyPassByDay = new HashMap<>();
        for (Object[] row : paymentRepository.summarizeValidDailyByTypeBetween(fromDateTime, toDateTimeExclusive)) {
            LocalDate day = toLocalDate(row[0]);
            PaymentType type = PaymentType.valueOf(row[1].toString());
            BigDecimal amount = toMoney(row[2]);
            if (type == PaymentType.MEMBERSHIP) {
                membershipByDay.put(day, amount);
            } else if (type == PaymentType.DAILY_PASS) {
                dailyPassByDay.put(day, amount);
            }
        }

        Map<LocalDate, BigDecimal> expensesByDay = new HashMap<>();
        for (Object[] row : expenseRepository.summarizeDailyBetween(range.from(), range.to())) {
            expensesByDay.put(toLocalDate(row[0]), toMoney(row[1]));
        }

        List<RevenuePointResponse> points = new ArrayList<>((int) totalDays);
        for (LocalDate current = range.from(); !current.isAfter(range.to()); current = current.plusDays(1)) {
            BigDecimal membershipRev = membershipByDay.getOrDefault(current, ZERO);
            BigDecimal dailyPassRev = dailyPassByDay.getOrDefault(current, ZERO);
            BigDecimal totalRev = membershipRev.add(dailyPassRev).setScale(2, RoundingMode.HALF_UP);
            BigDecimal expenses = expensesByDay.getOrDefault(current, ZERO);
            BigDecimal adminResult = totalRev.subtract(expenses).setScale(2, RoundingMode.HALF_UP);

            points.add(new RevenuePointResponse(
                    current,
                    membershipRev,
                    dailyPassRev,
                    totalRev,
                    expenses,
                    adminResult
            ));
        }

        return points;
    }

    @Transactional(readOnly = true)
    public RevenueByTypeResponse getRevenueByType(LocalDate fromDate, LocalDate toDate) {
        DateRange range = resolveRange(fromDate, toDate);
        LocalDateTime fromDateTime = range.from().atStartOfDay();
        LocalDateTime toDateTimeExclusive = range.to().plusDays(1).atStartOfDay();

        Map<PaymentType, AmountCount> byType = new EnumMap<>(PaymentType.class);
        BigDecimal totalRevenue = ZERO;
        for (Object[] row : paymentRepository.summarizeValidByTypeBetween(fromDateTime, toDateTimeExclusive)) {
            PaymentType type = (PaymentType) row[0];
            BigDecimal amount = toMoney(row[1]);
            long count = ((Number) row[2]).longValue();
            byType.put(type, new AmountCount(amount, count));
            totalRevenue = totalRevenue.add(amount);
        }
        totalRevenue = totalRevenue.setScale(2, RoundingMode.HALF_UP);

        Map<PaymentMethod, AmountCount> byMethod = new EnumMap<>(PaymentMethod.class);
        for (Object[] row : paymentRepository.summarizeValidByMethodBetween(fromDateTime, toDateTimeExclusive)) {
            PaymentMethod method = (PaymentMethod) row[0];
            byMethod.put(method, new AmountCount(toMoney(row[1]), ((Number) row[2]).longValue()));
        }

        Map<ExpenseCategory, AmountCount> byCategory = new EnumMap<>(ExpenseCategory.class);
        BigDecimal totalExpenses = ZERO;
        for (Object[] row : expenseRepository.summarizeByCategoryBetween(range.from(), range.to())) {
            ExpenseCategory category = (ExpenseCategory) row[0];
            BigDecimal amount = toMoney(row[1]);
            long count = ((Number) row[2]).longValue();
            byCategory.put(category, new AmountCount(amount, count));
            totalExpenses = totalExpenses.add(amount);
        }
        totalExpenses = totalExpenses.setScale(2, RoundingMode.HALF_UP);

        BigDecimal finalTotalRevenue = totalRevenue;
        List<RevenueByTypeResponse.ServiceBreakdown> serviceList = List.of(PaymentType.values()).stream()
                .map(type -> {
                    AmountCount ac = byType.getOrDefault(type, AmountCount.EMPTY);
                    return new RevenueByTypeResponse.ServiceBreakdown(
                            type, ac.amount(), ac.count(), percentage(ac.amount(), finalTotalRevenue)
                    );
                })
                .toList();

        List<RevenueByTypeResponse.MethodBreakdown> methodList = List.of(PaymentMethod.values()).stream()
                .map(method -> {
                    AmountCount ac = byMethod.getOrDefault(method, AmountCount.EMPTY);
                    return new RevenueByTypeResponse.MethodBreakdown(
                            method, ac.amount(), ac.count(), percentage(ac.amount(), finalTotalRevenue)
                    );
                })
                .toList();

        BigDecimal finalTotalExpenses = totalExpenses;
        List<RevenueByTypeResponse.ExpenseCategoryBreakdown> expenseList = List.of(ExpenseCategory.values()).stream()
                .map(category -> {
                    AmountCount ac = byCategory.getOrDefault(category, AmountCount.EMPTY);
                    return new RevenueByTypeResponse.ExpenseCategoryBreakdown(
                            category, ac.amount(), ac.count(), percentage(ac.amount(), finalTotalExpenses)
                    );
                })
                .toList();

        return new RevenueByTypeResponse(
                range.from(),
                range.to(),
                totalRevenue,
                totalExpenses,
                serviceList,
                methodList,
                expenseList
        );
    }

    private DateRange resolveRange(LocalDate fromDate, LocalDate toDate) {
        LocalDate today = LocalDate.now(clock);
        LocalDate resolvedFrom = fromDate != null ? fromDate : today.withDayOfMonth(1);
        LocalDate resolvedTo = toDate != null ? toDate : today;
        if (resolvedFrom.isAfter(resolvedTo)) {
            throw new BusinessRuleException("La fecha inicial no puede ser posterior a la fecha final");
        }
        return new DateRange(resolvedFrom, resolvedTo);
    }

    private PendingSummary readPendingBalances() {
        List<Object[]> rows = membershipRepository.summarizePendingBalances();
        if (rows.isEmpty() || rows.getFirst() == null) {
            return new PendingSummary(ZERO, 0L);
        }
        Object[] row = rows.getFirst();
        BigDecimal balance = toMoney(row[0]);
        long count = row[1] != null ? ((Number) row[1]).longValue() : 0L;
        return new PendingSummary(balance, count);
    }

    private BigDecimal toMoney(Object value) {
        if (value == null) {
            return ZERO;
        }
        if (value instanceof BigDecimal bd) {
            return bd.setScale(2, RoundingMode.HALF_UP);
        }
        if (value instanceof Number num) {
            return BigDecimal.valueOf(num.doubleValue()).setScale(2, RoundingMode.HALF_UP);
        }
        return new BigDecimal(value.toString()).setScale(2, RoundingMode.HALF_UP);
    }

    private LocalDate toLocalDate(Object value) {
        if (value instanceof LocalDate ld) {
            return ld;
        }
        if (value instanceof Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        return LocalDate.parse(value.toString());
    }

    private BigDecimal percentage(BigDecimal part, BigDecimal total) {
        if (total == null || total.compareTo(BigDecimal.ZERO) <= 0 || part == null || part.compareTo(BigDecimal.ZERO) <= 0) {
            return ZERO;
        }
        return part.multiply(HUNDRED).divide(total, 2, RoundingMode.HALF_UP);
    }

    private record DateRange(LocalDate from, LocalDate to) {
    }

    private record PendingSummary(BigDecimal totalBalance, long count) {
    }

    private record AmountCount(BigDecimal amount, long count) {
        private static final AmountCount EMPTY = new AmountCount(ZERO, 0L);
    }
}
