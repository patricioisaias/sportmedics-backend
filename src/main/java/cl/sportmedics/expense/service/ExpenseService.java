package cl.sportmedics.expense.service;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.ExpenseCategory;
import cl.sportmedics.common.exception.BusinessRuleException;
import cl.sportmedics.common.exception.ResourceNotFoundException;
import cl.sportmedics.common.util.ExcelExportUtils;
import cl.sportmedics.common.util.ExcelExportUtils.CellVal;
import cl.sportmedics.common.util.ExcelExportUtils.ColumnSpec;
import cl.sportmedics.expense.dto.ExpenseResponse;
import cl.sportmedics.expense.dto.RegisterExpenseRequest;
import cl.sportmedics.expense.entity.Expense;
import cl.sportmedics.expense.repository.ExpenseRepository;
import cl.sportmedics.expense.repository.ExpenseSpecifications;
import cl.sportmedics.security.service.CurrentUserProvider;
import cl.sportmedics.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Service
public class ExpenseService {

    private static final String ENTITY_NAME = "EXPENSE";

    private final ExpenseRepository expenseRepository;
    private final CurrentUserProvider currentUserProvider;
    private final AuditService auditService;
    private final Clock clock;

    public ExpenseService(
            ExpenseRepository expenseRepository,
            CurrentUserProvider currentUserProvider,
            AuditService auditService,
            Clock clock
    ) {
        this.expenseRepository = expenseRepository;
        this.currentUserProvider = currentUserProvider;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<ExpenseResponse> findAll(
            ExpenseCategory category,
            LocalDate fromDate,
            LocalDate toDate,
            Pageable pageable
    ) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessRuleException("La fecha inicial no puede ser posterior a la fecha final");
        }
        return expenseRepository.findAll(
                ExpenseSpecifications.withFilters(category, fromDate, toDate),
                pageable
        ).map(ExpenseResponse::from);
    }

    @Transactional(readOnly = true)
    public byte[] exportExcel(ExpenseCategory category, LocalDate fromDate, LocalDate toDate) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessRuleException("La fecha inicial no puede ser posterior a la fecha final");
        }
        List<Expense> expenses = expenseRepository.findAll(
                ExpenseSpecifications.withFilters(category, fromDate, toDate),
                Sort.by(Sort.Direction.DESC, "expenseDate")
        );
        List<ColumnSpec> columns = List.of(
                new ColumnSpec("ID", 8),
                new ColumnSpec("Fecha", 14),
                new ColumnSpec("Categoría", 20),
                new ColumnSpec("Descripción", 36),
                new ColumnSpec("Monto", 16),
                new ColumnSpec("Registrado Por", 24)
        );
        List<List<CellVal>> rows = expenses.stream()
                .map(ExpenseResponse::from)
                .map(e -> List.of(
                        ExcelExportUtils.integer(e.id()),
                        ExcelExportUtils.date(e.expenseDate()),
                        ExcelExportUtils.text(ExcelExportUtils.expenseCategoryLabel(e.category())),
                        ExcelExportUtils.text(e.description()),
                        ExcelExportUtils.money(e.amount()),
                        ExcelExportUtils.text(e.registeredByName())
                ))
                .toList();
        return ExcelExportUtils.buildWorkbook("Gastos", columns, rows);
    }

    public String buildExportFilename() {
        return "sportmedics-gastos-" + LocalDate.now(clock) + ".xlsx";
    }

    @Transactional(readOnly = true)
    public ExpenseResponse findById(Long id) {
        Expense expense = expenseRepository.findDetailedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Gasto", id));
        return ExpenseResponse.from(expense);
    }

    @Transactional
    public ExpenseResponse register(RegisterExpenseRequest request) {
        User actor = currentUserProvider.getCurrentUser();

        Expense expense = new Expense();
        expense.setRegisteredBy(actor);
        expense.setDescription(request.description().trim());
        expense.setCategory(request.category());
        expense.setAmount(request.amount().setScale(2, RoundingMode.HALF_UP));
        expense.setExpenseDate(request.expenseDate() != null ? request.expenseDate() : LocalDate.now(clock));

        Expense saved = expenseRepository.save(expense);

        auditService.record(actor, AuditAction.EXPENSE_REGISTERED, ENTITY_NAME, saved.getId(), Map.of(
                "category", saved.getCategory().name(),
                "amount", saved.getAmount().toPlainString(),
                "expenseDate", saved.getExpenseDate().toString()
        ));

        return ExpenseResponse.from(saved);
    }
}
