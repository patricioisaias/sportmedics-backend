package cl.sportmedics.payment.repository;

import cl.sportmedics.common.enums.PaymentMethod;
import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.common.enums.PaymentType;
import cl.sportmedics.payment.entity.Payment;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class PaymentSpecifications {

    private PaymentSpecifications() {
    }

    public static Specification<Payment> withFilters(
            PaymentType type,
            PaymentStatus status,
            PaymentMethod method,
            Long studentId,
            Long membershipId,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (type != null) {
                predicates.add(cb.equal(root.get("type"), type));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (method != null) {
                predicates.add(cb.equal(root.get("method"), method));
            }
            if (studentId != null) {
                predicates.add(cb.equal(root.get("student").get("id"), studentId));
            }
            if (membershipId != null) {
                predicates.add(cb.equal(root.get("membership").get("id"), membershipId));
            }
            if (fromDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("paidAt"), fromDate.atStartOfDay()));
            }
            if (toDate != null) {
                predicates.add(cb.lessThan(root.get("paidAt"), toDate.plusDays(1).atStartOfDay()));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
