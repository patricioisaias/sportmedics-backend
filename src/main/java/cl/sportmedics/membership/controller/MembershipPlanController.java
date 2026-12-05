package cl.sportmedics.membership.controller;

import cl.sportmedics.membership.dto.ChangeMembershipPlanStatusRequest;
import cl.sportmedics.membership.dto.CreateMembershipPlanRequest;
import cl.sportmedics.membership.dto.MembershipPlanResponse;
import cl.sportmedics.membership.dto.UpdateMembershipPlanRequest;
import cl.sportmedics.membership.service.MembershipPlanService;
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
@RequestMapping("/api/v1/membership-plans")
@Tag(name = "Planes de membresía", description = "Catálogo configurable de planes de mensualidad")
public class MembershipPlanController {

    private final MembershipPlanService membershipPlanService;

    public MembershipPlanController(MembershipPlanService membershipPlanService) {
        this.membershipPlanService = membershipPlanService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER', 'TRAINER')")
    @Operation(summary = "Listar planes de membresía")
    public ResponseEntity<List<MembershipPlanResponse>> findAll(
            @RequestParam(defaultValue = "false") boolean activeOnly
    ) {
        return ResponseEntity.ok(membershipPlanService.findAll(activeOnly));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'TRAINER')")
    @Operation(summary = "Consultar plan de membresía por ID")
    public ResponseEntity<MembershipPlanResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(membershipPlanService.findById(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('OWNER')")
    @Operation(summary = "Crear plan de membresía (solo OWNER)")
    public ResponseEntity<MembershipPlanResponse> create(@Valid @RequestBody CreateMembershipPlanRequest request) {
        MembershipPlanResponse created = membershipPlanService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('OWNER')")
    @Operation(summary = "Actualizar plan de membresía (solo OWNER; no altera membresías históricas)")
    public ResponseEntity<MembershipPlanResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateMembershipPlanRequest request
    ) {
        return ResponseEntity.ok(membershipPlanService.update(id, request));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('OWNER')")
    @Operation(summary = "Activar o desactivar plan de membresía (baja lógica, solo OWNER)")
    public ResponseEntity<MembershipPlanResponse> changeStatus(
            @PathVariable Long id,
            @Valid @RequestBody ChangeMembershipPlanStatusRequest request
    ) {
        return ResponseEntity.ok(membershipPlanService.changeStatus(id, request));
    }
}
