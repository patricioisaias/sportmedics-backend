package cl.sportmedics.attendance.controller;

import cl.sportmedics.attendance.dto.AttendanceResponse;
import cl.sportmedics.attendance.dto.RegisterAttendanceRequest;
import cl.sportmedics.attendance.service.AttendanceService;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/attendances")
@PreAuthorize("hasAnyRole('OWNER', 'TRAINER')")
@Tag(name = "Asistencias", description = "Registro opcional de visitas de alumnos (no determina pagos ni vigencia)")
public class AttendanceController {

    private final AttendanceService attendanceService;

    public AttendanceController(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @GetMapping
    @Operation(summary = "Consultar asistencias registradas por período y/o alumno")
    public ResponseEntity<Page<AttendanceResponse>> findAll(
            @RequestParam(required = false) Long studentId,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @PageableDefault(size = 20, sort = "attendedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(attendanceService.findAll(studentId, fromDate, toDate, pageable));
    }

    @PostMapping
    @Operation(summary = "Registrar asistencia manual de un alumno")
    public ResponseEntity<AttendanceResponse> register(@Valid @RequestBody RegisterAttendanceRequest request) {
        AttendanceResponse created = attendanceService.register(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }
}
