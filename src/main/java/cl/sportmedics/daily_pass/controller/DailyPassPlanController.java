package cl.sportmedics.daily_pass.controller;

import cl.sportmedics.daily_pass.dto.ChangeDailyPassPlanStatusRequest;
import cl.sportmedics.daily_pass.dto.CreateDailyPassPlanRequest;
import cl.sportmedics.daily_pass.dto.DailyPassPlanResponse;
import cl.sportmedics.daily_pass.dto.UpdateDailyPassPlanRequest;
import cl.sportmedics.daily_pass.service.DailyPassPlanService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/v1/daily-pass-plans")
@Tag(name = "Planes de pases diarios", description = "Catálogo configurable de pases diarios")
public class DailyPassPlanController {

    private final DailyPassPlanService dailyPassPlanService;

    public DailyPassPlanController(DailyPassPlanService dailyPassPlanService) {
        this.dailyPassPlanService = dailyPassPlanService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER', 'TRAINER')")
    @Operation(summary = "Listar planes de pases diarios")
    public ResponseEntity<List<DailyPassPlanResponse>> findAll(
            @RequestParam(defaultValue = "false") boolean activeOnly
    ) {
        return ResponseEntity.ok(dailyPassPlanService.findAll(activeOnly));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'TRAINER')")
    @Operation(summary = "Consultar plan de pase diario por ID")
    public ResponseEntity<DailyPassPlanResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(dailyPassPlanService.findById(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('OWNER')")
    @Operation(summary = "Crear plan de pase diario (solo OWNER)")
    public ResponseEntity<DailyPassPlanResponse> create(@Valid @RequestBody CreateDailyPassPlanRequest request) {
        DailyPassPlanResponse created = dailyPassPlanService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('OWNER')")
    @Operation(summary = "Actualizar plan de pase diario (solo OWNER; no altera ventas históricas)")
    public ResponseEntity<DailyPassPlanResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateDailyPassPlanRequest request
    ) {
        return ResponseEntity.ok(dailyPassPlanService.update(id, request));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('OWNER')")
    @Operation(summary = "Activar o desactivar plan de pase diario (baja lógica, solo OWNER)")
    public ResponseEntity<DailyPassPlanResponse> changeStatus(
            @PathVariable Long id,
            @Valid @RequestBody ChangeDailyPassPlanStatusRequest request
    ) {
        return ResponseEntity.ok(dailyPassPlanService.changeStatus(id, request));
    }
}
