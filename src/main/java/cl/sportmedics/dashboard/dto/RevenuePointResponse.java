package cl.sportmedics.dashboard.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RevenuePointResponse(
        LocalDate date,
        BigDecimal membershipRevenue,
        BigDecimal dailyPassRevenue,
        BigDecimal totalRevenue,
        BigDecimal expenses,
        BigDecimal administrativeResult
) {
}
