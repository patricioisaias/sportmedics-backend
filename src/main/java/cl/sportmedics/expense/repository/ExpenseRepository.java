package cl.sportmedics.expense.repository;

import cl.sportmedics.common.enums.ExpenseCategory;
import cl.sportmedics.expense.entity.Expense;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ExpenseRepository extends JpaRepository<Expense, Long>, JpaSpecificationExecutor<Expense> {

    @Override
    @EntityGraph(attributePaths = {"registeredBy"})
    Page<Expense> findAll(Specification<Expense> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"registeredBy"})
    List<Expense> findAll(Specification<Expense> spec, Sort sort);

    @EntityGraph(attributePaths = {"registeredBy"})
    Optional<Expense> findDetailedById(Long id);

    Page<Expense> findByExpenseDateBetweenOrderByExpenseDateDesc(LocalDate from, LocalDate to, Pageable pageable);

    Page<Expense> findByCategoryAndExpenseDateBetweenOrderByExpenseDateDesc(
            ExpenseCategory category,
            LocalDate from,
            LocalDate to,
            Pageable pageable
    );

    @Query("""
            SELECT COALESCE(SUM(e.amount), 0)
            FROM Expense e
            WHERE e.expenseDate BETWEEN :fromDate AND :toDate
            """)
    BigDecimal sumAmountBetween(@Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate);

    @Query("""
            SELECT e.category, COALESCE(SUM(e.amount), 0), COUNT(e)
            FROM Expense e
            WHERE e.expenseDate BETWEEN :fromDate AND :toDate
            GROUP BY e.category
            """)
    List<Object[]> summarizeByCategoryBetween(@Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate);

    @Query("""
            SELECT e.expenseDate, COALESCE(SUM(e.amount), 0)
            FROM Expense e
            WHERE e.expenseDate BETWEEN :fromDate AND :toDate
            GROUP BY e.expenseDate
            ORDER BY e.expenseDate ASC
            """)
    List<Object[]> summarizeDailyBetween(@Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate);
}
