package cl.sportmedics.payment.controller;

import cl.sportmedics.common.enums.PaymentMethod;
import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.common.enums.PaymentType;
import cl.sportmedics.common.util.ExcelExportUtils;
import cl.sportmedics.payment.dto.PaymentResponse;
import cl.sportmedics.payment.dto.RegisterPaymentRequest;
import cl.sportmedics.payment.dto.VoidPaymentRequest;
import cl.sportmedics.payment.service.PaymentService;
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
@RequestMapping("/api/v1/payments")
@Tag(name = "Pagos y pases diarios", description = "Registro de pagos de membresías, venta de pases diarios y anulaciones trazables")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER', 'TRAINER')")
    @Operation(summary = "Consultar pagos paginados con filtros opcionales")
    public ResponseEntity<Page<PaymentResponse>> findAll(
            @RequestParam(required = false) PaymentType type,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) PaymentMethod method,
            @RequestParam(required = false) Long studentId,
            @RequestParam(required = false) Long membershipId,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @PageableDefault(size = 20, sort = "paidAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(
                paymentService.findAll(type, status, method, studentId, membershipId, fromDate, toDate, pageable)
        );
    }

    @GetMapping(value = "/export", produces = ExcelExportUtils.XLSX_MEDIA_TYPE)
    @PreAuthorize("hasRole('OWNER')")
    @Operation(summary = "Exportar pagos filtrados en Excel (.xlsx) (solo OWNER)")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(required = false) PaymentType type,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) PaymentMethod method,
            @RequestParam(required = false) Long studentId,
            @RequestParam(required = false) Long membershipId,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate
    ) {
        byte[] xlsxBytes = paymentService.exportExcel(type, status, method, studentId, membershipId, fromDate, toDate);
        String filename = paymentService.buildExportFilename();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(ExcelExportUtils.XLSX_MEDIA_TYPE));
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return ResponseEntity.ok().headers(headers).body(xlsxBytes);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'TRAINER')")
    @Operation(summary = "Consultar detalle de un pago por ID")
    public ResponseEntity<PaymentResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(paymentService.findById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER', 'TRAINER')")
    @Operation(summary = "Registrar pago de membresía o venta de pase diario")
    public ResponseEntity<PaymentResponse> register(@Valid @RequestBody RegisterPaymentRequest request) {
        PaymentResponse created = paymentService.register(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PostMapping("/{id}/void")
    @PreAuthorize("hasRole('OWNER')")
    @Operation(summary = "Anular pago de manera trazable sin borrado físico (solo OWNER)")
    public ResponseEntity<PaymentResponse> voidPayment(
            @PathVariable Long id,
            @Valid @RequestBody VoidPaymentRequest request
    ) {
        return ResponseEntity.ok(paymentService.voidPayment(id, request));
    }
}
