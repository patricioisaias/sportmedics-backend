package cl.sportmedics.payment.repository;

import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.payment.entity.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Page<Payment> findByStudentIdOrderByPaidAtDesc(Long studentId, Pageable pageable);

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
}
