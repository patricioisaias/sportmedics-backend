package cl.sportmedics.student.repository;

import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.student.entity.Student;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

public final class StudentSpecifications {

    private StudentSpecifications() {
    }

    public static Specification<Student> withFilters(String query, StudentStatus status) {
        return (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }

            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase() + "%";
                Expression<String> firstName = cb.lower(root.get("firstName"));
                Expression<String> lastName = cb.lower(root.get("lastName"));
                Expression<String> fullName = cb.concat(cb.concat(firstName, " "), lastName);
                Expression<String> phone = cb.lower(root.get("phone"));

                predicates.add(cb.or(
                        cb.like(firstName, pattern),
                        cb.like(lastName, pattern),
                        cb.like(fullName, pattern),
                        cb.like(phone, pattern)
                ));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
