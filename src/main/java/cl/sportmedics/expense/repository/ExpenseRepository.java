package cl.sportmedics.expense.repository;

import cl.sportmedics.common.enums.ExpenseCategory;
import cl.sportmedics.expense.entity.Expense;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.LocalDate;
import java.util.Optional;

public interface ExpenseRepository extends JpaRepository<Expense, Long>, JpaSpecificationExecutor<Expense> {

    @Override
    @EntityGraph(attributePaths = {"registeredBy"})
    Page<Expense> findAll(Specification<Expense> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"registeredBy"})
    Optional<Expense> findDetailedById(Long id);

    Page<Expense> findByExpenseDateBetweenOrderByExpenseDateDesc(LocalDate from, LocalDate to, Pageable pageable);

    Page<Expense> findByCategoryAndExpenseDateBetweenOrderByExpenseDateDesc(
            ExpenseCategory category,
            LocalDate from,
            LocalDate to,
            Pageable pageable
    );
}
