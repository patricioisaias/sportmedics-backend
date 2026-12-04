package cl.duoc.sportmedics.student.repository;

import cl.duoc.sportmedics.common.enums.StudentStatus;
import cl.duoc.sportmedics.student.entity.Student;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface StudentRepository extends JpaRepository<Student, Long>, JpaSpecificationExecutor<Student> {

    long countByStatus(StudentStatus status);
}
