package cl.sportmedics.expense.dto;

import cl.sportmedics.common.enums.ExpenseCategory;
import cl.sportmedics.expense.entity.Expense;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record ExpenseResponse(
        Long id,
        String description,
        ExpenseCategory category,
        BigDecimal amount,
        LocalDate expenseDate,
        Long registeredById,
        String registeredByName,
        LocalDateTime createdAt
) {
    public static ExpenseResponse from(Expense expense) {
        return new ExpenseResponse(
                expense.getId(),
                expense.getDescription(),
                expense.getCategory(),
                expense.getAmount().setScale(2, RoundingMode.HALF_UP),
                expense.getExpenseDate(),
                expense.getRegisteredBy().getId(),
                expense.getRegisteredBy().getFullName(),
                expense.getCreatedAt()
        );
    }
}
