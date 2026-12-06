package cl.sportmedics.student.repository;

import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.common.enums.StudentOperationalFilter;
import cl.sportmedics.common.enums.StudentStatus;
import cl.sportmedics.membership.entity.Membership;
import cl.sportmedics.payment.entity.Payment;
import cl.sportmedics.student.entity.Student;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class StudentSpecifications {

    private StudentSpecifications() {
    }

    public static Specification<Student> withFilters(String query, StudentStatus status) {
        return withFilters(query, status, null, LocalDate.now());
    }

    public static Specification<Student> withFilters(
            String query,
            StudentStatus status,
            StudentOperationalFilter membershipFilter,
            LocalDate today
    ) {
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

            if (membershipFilter != null && criteriaQuery != null) {
                switch (membershipFilter) {
                    case EXPIRING -> {
                        Subquery<Long> sub = criteriaQuery.subquery(Long.class);
                        Root<Membership> m = sub.from(Membership.class);
                        sub.select(m.get("id")).where(
                                cb.equal(m.get("student"), root),
                                cb.equal(m.get("status"), MembershipStatus.ACTIVE),
                                cb.between(m.get("endDate"), today, today.plusDays(7))
                        );
                        predicates.add(cb.exists(sub));
                    }
                    case PENDING_BALANCE -> {
                        Subquery<Long> memSub = criteriaQuery.subquery(Long.class);
                        Root<Membership> m = memSub.from(Membership.class);

                        Subquery<BigDecimal> paidSub = memSub.subquery(BigDecimal.class);
                        Root<Payment> p = paidSub.from(Payment.class);
                        paidSub.select(cb.coalesce(cb.sum(p.get("amount")), BigDecimal.ZERO))
                                .where(
                                        cb.equal(p.get("membership"), m),
                                        cb.equal(p.get("status"), PaymentStatus.VALID)
                                );

                        memSub.select(m.get("id")).where(
                                cb.equal(m.get("student"), root),
                                cb.notEqual(m.get("status"), MembershipStatus.CANCELLED),
                                cb.greaterThan(m.get("price"), paidSub)
                        );
                        predicates.add(cb.exists(memSub));
                    }
                    case EXPIRED -> {
                        Subquery<Long> hasAnySub = criteriaQuery.subquery(Long.class);
                        Root<Membership> anyM = hasAnySub.from(Membership.class);
                        hasAnySub.select(anyM.get("id")).where(
                                cb.equal(anyM.get("student"), root),
                                cb.notEqual(anyM.get("status"), MembershipStatus.CANCELLED)
                        );

                        Subquery<Long> hasActiveSub = criteriaQuery.subquery(Long.class);
                        Root<Membership> activeM = hasActiveSub.from(Membership.class);
                        hasActiveSub.select(activeM.get("id")).where(
                                cb.equal(activeM.get("student"), root),
                                cb.equal(activeM.get("status"), MembershipStatus.ACTIVE),
                                cb.greaterThanOrEqualTo(activeM.get("endDate"), today)
                        );

                        predicates.add(cb.and(cb.exists(hasAnySub), cb.not(cb.exists(hasActiveSub))));
                    }
                    case NO_MEMBERSHIP -> {
                        Subquery<Long> hasAnySub = criteriaQuery.subquery(Long.class);
                        Root<Membership> anyM = hasAnySub.from(Membership.class);
                        hasAnySub.select(anyM.get("id")).where(
                                cb.equal(anyM.get("student"), root),
                                cb.notEqual(anyM.get("status"), MembershipStatus.CANCELLED)
                        );
                        predicates.add(cb.not(cb.exists(hasAnySub)));
                    }
                }
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
