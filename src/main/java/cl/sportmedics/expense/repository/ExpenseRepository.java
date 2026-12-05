package cl.sportmedics.expense.repository;

import cl.sportmedics.common.enums.ExpenseCategory;
import cl.sportmedics.expense.entity.Expense;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    Page<Expense> findByExpenseDateBetweenOrderByExpenseDateDesc(LocalDate from, LocalDate to, Pageable pageable);

    Page<Expense> findByCategoryAndExpenseDateBetweenOrderByExpenseDateDesc(
            ExpenseCategory category,
            LocalDate from,
            LocalDate to,
            Pageable pageable
    );
}
