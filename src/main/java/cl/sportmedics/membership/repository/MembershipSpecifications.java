package cl.sportmedics.membership.repository;

import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.membership.entity.Membership;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class MembershipSpecifications {

    private MembershipSpecifications() {
    }

    public static Specification<Membership> withFilters(
            Long studentId,
            MembershipStatus effectiveStatus,
            LocalDate today
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (studentId != null) {
                predicates.add(cb.equal(root.get("student").get("id"), studentId));
            }

            if (effectiveStatus != null) {
                switch (effectiveStatus) {
                    case ACTIVE -> predicates.add(cb.and(
                            cb.equal(root.get("status"), MembershipStatus.ACTIVE),
                            cb.greaterThanOrEqualTo(root.get("endDate"), today)
                    ));
                    case EXPIRED -> predicates.add(cb.or(
                            cb.equal(root.get("status"), MembershipStatus.EXPIRED),
                            cb.and(
                                    cb.equal(root.get("status"), MembershipStatus.ACTIVE),
                                    cb.lessThan(root.get("endDate"), today)
                            )
                    ));
                    case CANCELLED -> predicates.add(cb.equal(root.get("status"), MembershipStatus.CANCELLED));
                }
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
