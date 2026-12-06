package cl.sportmedics.student.controller;

import cl.sportmedics.attendance.dto.AttendanceResponse;
import cl.sportmedics.attendance.service.AttendanceService;
import cl.sportmedics.common.enums.StudentOperationalFilter;
import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.common.util.ExcelExportUtils;
import cl.sportmedics.membership.dto.MembershipResponse;
import cl.sportmedics.membership.service.MembershipService;
import cl.sportmedics.payment.dto.PaymentResponse;
import cl.sportmedics.payment.service.PaymentService;
import cl.sportmedics.student.dto.ChangeStudentStatusRequest;
import cl.sportmedics.student.dto.CreateStudentRequest;
import cl.sportmedics.student.dto.StudentResponse;
import cl.sportmedics.student.dto.UpdateStudentRequest;
import cl.sportmedics.student.service.StudentService;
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
@RequestMapping("/api/v1/students")
@PreAuthorize("hasAnyRole('OWNER', 'TRAINER')")
@Tag(name = "Alumnos", description = "Registro, búsqueda, actualización y baja lógica de alumnos")
public class StudentController {

    private final StudentService studentService;
    private final MembershipService membershipService;
    private final PaymentService paymentService;
    private final AttendanceService attendanceService;

    public StudentController(
            StudentService studentService,
            MembershipService membershipService,
            PaymentService paymentService,
            AttendanceService attendanceService
    ) {
        this.studentService = studentService;
        this.membershipService = membershipService;
        this.paymentService = paymentService;
        this.attendanceService = attendanceService;
    }

    @GetMapping
    @Operation(summary = "Listar alumnos paginados con resumen de membresía, saldo, búsqueda, filtros y orden")
    public ResponseEntity<Page<StudentResponse>> findAll(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) StudentStatus status,
            @RequestParam(required = false) StudentOperationalFilter membershipFilter,
            @PageableDefault(size = 20, sort = {"lastName", "firstName"}, direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(studentService.findAll(query, status, membershipFilter, pageable));
    }

    @GetMapping(value = "/export", produces = ExcelExportUtils.XLSX_MEDIA_TYPE)
    @Operation(summary = "Exportar lista completa de alumnos filtrada en Excel (.xlsx)")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) StudentStatus status,
            @RequestParam(required = false) StudentOperationalFilter membershipFilter,
            Sort sort
    ) {
        byte[] xlsxBytes = studentService.exportExcel(query, status, membershipFilter, sort);
        String filename = studentService.buildExportFilename(membershipFilter);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(ExcelExportUtils.XLSX_MEDIA_TYPE));
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return ResponseEntity.ok().headers(headers).body(xlsxBytes);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar ficha de un alumno por ID")
    public ResponseEntity<StudentResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(studentService.findById(id));
    }

    @GetMapping("/{id}/memberships")
    @Operation(summary = "Consultar historial de membresías de un alumno")
    public ResponseEntity<List<MembershipResponse>> findMemberships(@PathVariable Long id) {
        return ResponseEntity.ok(membershipService.findByStudentId(id));
    }

    @GetMapping("/{id}/payments")
    @Operation(summary = "Consultar historial paginado de pagos de un alumno")
    public ResponseEntity<Page<PaymentResponse>> findPayments(
            @PathVariable Long id,
            @PageableDefault(size = 20, sort = "paidAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(paymentService.findByStudentId(id, pageable));
    }

    @GetMapping("/{id}/attendances")
    @Operation(summary = "Consultar asistencias opcionales registradas para un alumno")
    public ResponseEntity<Page<AttendanceResponse>> findAttendances(
            @PathVariable Long id,
            @PageableDefault(size = 20, sort = "attendedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(attendanceService.findByStudentId(id, pageable));
    }

    @PostMapping
    @Operation(summary = "Crear alumno")
    public ResponseEntity<StudentResponse> create(@Valid @RequestBody CreateStudentRequest request) {
        StudentResponse created = studentService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Actualizar ficha de un alumno")
    public ResponseEntity<StudentResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateStudentRequest request
    ) {
        return ResponseEntity.ok(studentService.update(id, request));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Cambiar estado de un alumno (baja lógica, sin eliminación física)")
    public ResponseEntity<StudentResponse> changeStatus(
            @PathVariable Long id,
            @Valid @RequestBody ChangeStudentStatusRequest request
    ) {
        return ResponseEntity.ok(studentService.changeStatus(id, request));
    }
}
