package cl.sportmedics.payment.repository;

import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.payment.entity.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {

    @Override
    @EntityGraph(attributePaths = {"student", "membership", "dailyPassPlan", "registeredBy", "voidedBy"})
    Page<Payment> findAll(Specification<Payment> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"student", "membership", "dailyPassPlan", "registeredBy", "voidedBy"})
    List<Payment> findAll(Specification<Payment> spec, Sort sort);

    @EntityGraph(attributePaths = {"student", "membership", "dailyPassPlan", "registeredBy", "voidedBy"})
    Optional<Payment> findDetailedById(Long id);

    @EntityGraph(attributePaths = {"student", "membership", "dailyPassPlan", "registeredBy", "voidedBy"})
    Page<Payment> findByStudentIdOrderByPaidAtDesc(Long studentId, Pageable pageable);

    @EntityGraph(attributePaths = {"student", "membership", "dailyPassPlan", "registeredBy", "voidedBy"})
    List<Payment> findByMembershipIdOrderByPaidAtDesc(Long membershipId);

    @Query("""
            SELECT COALESCE(SUM(p.amount), 0)
            FROM Payment p
            WHERE p.membership.id = :membershipId
              AND p.status = :status
            """)
    BigDecimal sumAmountByMembershipIdAndStatus(
            @Param("membershipId") Long membershipId,
            @Param("status") PaymentStatus status
    );

    @Query("""
            SELECT p.membership.id, COALESCE(SUM(p.amount), 0)
            FROM Payment p
            WHERE p.membership.id IN :membershipIds
              AND p.status = :status
            GROUP BY p.membership.id
            """)
    List<Object[]> sumAmountByMembershipIdsAndStatus(
            @Param("membershipIds") Collection<Long> membershipIds,
            @Param("status") PaymentStatus status
    );

    @Query("""
            SELECT p.type, COALESCE(SUM(p.amount), 0), COUNT(p)
            FROM Payment p
            WHERE p.status = cl.sportmedics.common.enums.PaymentStatus.VALID
              AND p.paidAt >= :from
              AND p.paidAt < :toExclusive
            GROUP BY p.type
            """)
    List<Object[]> summarizeValidByTypeBetween(
            @Param("from") LocalDateTime from,
            @Param("toExclusive") LocalDateTime toExclusive
    );

    @Query("""
            SELECT p.method, COALESCE(SUM(p.amount), 0), COUNT(p)
            FROM Payment p
            WHERE p.status = cl.sportmedics.common.enums.PaymentStatus.VALID
              AND p.paidAt >= :from
              AND p.paidAt < :toExclusive
            GROUP BY p.method
            """)
    List<Object[]> summarizeValidByMethodBetween(
            @Param("from") LocalDateTime from,
            @Param("toExclusive") LocalDateTime toExclusive
    );

    @Query(value = """
            SELECT DATE(p.paid_at) AS pay_date, p.type, COALESCE(SUM(p.amount), 0) AS total_amount
            FROM payments p
            WHERE p.status = 'VALID'
              AND p.paid_at >= :from
              AND p.paid_at < :toExclusive
            GROUP BY DATE(p.paid_at), p.type
            ORDER BY pay_date ASC
            """, nativeQuery = true)
    List<Object[]> summarizeValidDailyByTypeBetween(
            @Param("from") LocalDateTime from,
            @Param("toExclusive") LocalDateTime toExclusive
    );
}
