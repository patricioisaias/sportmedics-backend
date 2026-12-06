package cl.sportmedics.expense.controller;

import cl.sportmedics.common.enums.ExpenseCategory;
import cl.sportmedics.common.util.ExcelExportUtils;
import cl.sportmedics.expense.dto.ExpenseResponse;
import cl.sportmedics.expense.dto.RegisterExpenseRequest;
import cl.sportmedics.expense.service.ExpenseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/expenses")
@PreAuthorize("hasRole('OWNER')")
@Tag(name = "Gastos", description = "Registro y consulta de gastos administrativos (solo OWNER)")
public class ExpenseController {

    private final ExpenseService expenseService;

    public ExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @GetMapping
    @Operation(summary = "Consultar gastos paginados por categoría y período (solo OWNER)")
    public ResponseEntity<Page<ExpenseResponse>> findAll(
            @RequestParam(required = false) ExpenseCategory category,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @PageableDefault(size = 20, sort = "expenseDate", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(expenseService.findAll(category, fromDate, toDate, pageable));
    }

    @GetMapping(value = "/export", produces = ExcelExportUtils.XLSX_MEDIA_TYPE)
    @Operation(summary = "Exportar gastos filtrados en Excel (.xlsx) (solo OWNER)")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(required = false) ExpenseCategory category,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate
    ) {
        byte[] xlsxBytes = expenseService.exportExcel(category, fromDate, toDate);
        String filename = expenseService.buildExportFilename();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(ExcelExportUtils.XLSX_MEDIA_TYPE));
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return ResponseEntity.ok().headers(headers).body(xlsxBytes);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar detalle de un gasto por ID (solo OWNER)")
    public ResponseEntity<ExpenseResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(expenseService.findById(id));
    }

    @PostMapping
    @Operation(summary = "Registrar gasto administrativo (solo OWNER)")
    public ResponseEntity<ExpenseResponse> register(@Valid @RequestBody RegisterExpenseRequest request) {
        ExpenseResponse created = expenseService.register(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }
}
