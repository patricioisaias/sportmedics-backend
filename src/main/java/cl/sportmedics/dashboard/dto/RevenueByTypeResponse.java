package cl.sportmedics.dashboard.dto;

import cl.sportmedics.common.enums.ExpenseCategory;
import cl.sportmedics.common.enums.PaymentMethod;
import cl.sportmedics.common.enums.PaymentType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record RevenueByTypeResponse(
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal totalRevenue,
        BigDecimal totalExpenses,
        List<ServiceBreakdown> revenueByType,
        List<MethodBreakdown> revenueByMethod,
        List<ExpenseCategoryBreakdown> expensesByCategory
) {
    public record ServiceBreakdown(
            PaymentType type,
            BigDecimal amount,
            long count,
            BigDecimal percentage
    ) {
    }

    public record MethodBreakdown(
            PaymentMethod method,
            BigDecimal amount,
            long count,
            BigDecimal percentage
    ) {
    }

    public record ExpenseCategoryBreakdown(
            ExpenseCategory category,
            BigDecimal amount,
            long count,
            BigDecimal percentage
    ) {
    }
}
