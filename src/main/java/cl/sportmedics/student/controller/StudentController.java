package cl.sportmedics.student.controller;

import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.membership.dto.MembershipResponse;
import cl.sportmedics.membership.service.MembershipService;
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

    public StudentController(StudentService studentService, MembershipService membershipService) {
        this.studentService = studentService;
        this.membershipService = membershipService;
    }

    @GetMapping
    @Operation(summary = "Listar alumnos paginados con búsqueda por nombre o teléfono y filtro por estado")
    public ResponseEntity<Page<StudentResponse>> findAll(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) StudentStatus status,
            @PageableDefault(size = 20, sort = {"lastName", "firstName"}, direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(studentService.findAll(query, status, pageable));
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
