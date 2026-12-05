package cl.sportmedics.dashboard.controller;

import cl.sportmedics.dashboard.dto.DashboardSummaryResponse;
import cl.sportmedics.dashboard.dto.OperationalDashboardResponse;
import cl.sportmedics.dashboard.dto.RevenueByTypeResponse;
import cl.sportmedics.dashboard.dto.RevenuePointResponse;
import cl.sportmedics.dashboard.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Dashboard y reportes", description = "Indicadores operativos y financieros basados en transacciones válidas")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/operational")
    @PreAuthorize("hasAnyRole('OWNER', 'TRAINER')")
    @Operation(summary = "Vista operativa del gimnasio sin montos financieros sensibles (OWNER y TRAINER)")
    public ResponseEntity<OperationalDashboardResponse> operational() {
        return ResponseEntity.ok(dashboardService.getOperationalDashboard());
    }

    @GetMapping("/summary")
    @PreAuthorize("hasRole('OWNER')")
    @Operation(summary = "Resumen principal administrativo y financiero por período (solo OWNER)")
    public ResponseEntity<DashboardSummaryResponse> summary(
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate
    ) {
        return ResponseEntity.ok(dashboardService.getSummary(fromDate, toDate));
    }

    @GetMapping("/revenue")
    @PreAuthorize("hasRole('OWNER')")
    @Operation(summary = "Serie diaria de ingresos, gastos y resultado administrativo por período (solo OWNER)")
    public ResponseEntity<List<RevenuePointResponse>> revenue(
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate
    ) {
        return ResponseEntity.ok(dashboardService.getDailyRevenue(fromDate, toDate));
    }

    @GetMapping("/revenue-by-type")
    @PreAuthorize("hasRole('OWNER')")
    @Operation(summary = "Desglose de ingresos por servicio/método y gastos por categoría (solo OWNER)")
    public ResponseEntity<RevenueByTypeResponse> revenueByType(
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate
    ) {
        return ResponseEntity.ok(dashboardService.getRevenueByType(fromDate, toDate));
    }
}
