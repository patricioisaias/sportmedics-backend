package cl.sportmedics.membership.controller;

import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.membership.dto.CreateMembershipRequest;
import cl.sportmedics.membership.dto.MembershipResponse;
import cl.sportmedics.membership.dto.RenewMembershipRequest;
import cl.sportmedics.membership.service.MembershipService;
import cl.sportmedics.payment.dto.PaymentResponse;
import cl.sportmedics.payment.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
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
import java.util.List;

@RestController
@RequestMapping("/api/v1/memberships")
@PreAuthorize("hasAnyRole('OWNER', 'TRAINER')")
@Tag(name = "Membresías", description = "Contratación, renovación manual, vigencia, vencimientos y cancelación de membresías")
public class MembershipController {

    private final MembershipService membershipService;
    private final PaymentService paymentService;

    public MembershipController(MembershipService membershipService, PaymentService paymentService) {
        this.membershipService = membershipService;
        this.paymentService = paymentService;
    }

    @GetMapping
    @Operation(summary = "Listar membresías paginadas con filtro opcional por alumno y estado efectivo")
    public ResponseEntity<Page<MembershipResponse>> findAll(
            @RequestParam(required = false) Long studentId,
            @RequestParam(required = false) MembershipStatus status,
            @PageableDefault(size = 20, sort = "startDate", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(membershipService.findAll(studentId, status, pageable));
    }

    @GetMapping("/expiring")
    @Operation(summary = "Consultar membresías vigentes próximas a vencer dentro de N días")
    public ResponseEntity<List<MembershipResponse>> findExpiring(
            @RequestParam(defaultValue = "7") int days
    ) {
        return ResponseEntity.ok(membershipService.findExpiring(days));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar detalle de una membresía con monto pagado y saldo pendiente")
    public ResponseEntity<MembershipResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(membershipService.findById(id));
    }

    @GetMapping("/{id}/payments")
    @Operation(summary = "Consultar pagos asociados a una membresía")
    public ResponseEntity<List<PaymentResponse>> findPayments(@PathVariable Long id) {
        return ResponseEntity.ok(paymentService.findByMembershipId(id));
    }

    @PostMapping
    @Operation(summary = "Contratar una nueva membresía")
    public ResponseEntity<MembershipResponse> create(@Valid @RequestBody CreateMembershipRequest request) {
        MembershipResponse created = membershipService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PostMapping("/{id}/renew")
    @Operation(summary = "Renovar manualmente una membresía (continua si está vigente o desde hoy si venció)")
    public ResponseEntity<MembershipResponse> renew(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) RenewMembershipRequest request
    ) {
        MembershipResponse renewed = membershipService.renew(id, request);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/memberships/{id}")
                .buildAndExpand(renewed.id())
                .toUri();
        return ResponseEntity.created(location).body(renewed);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancelar una membresía vigente (sin borrado físico)")
    public ResponseEntity<MembershipResponse> cancel(@PathVariable Long id) {
        return ResponseEntity.ok(membershipService.cancel(id));
    }
}
