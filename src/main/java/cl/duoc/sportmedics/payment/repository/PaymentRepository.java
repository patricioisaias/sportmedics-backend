package cl.duoc.sportmedics.payment.repository;

import cl.duoc.sportmedics.common.enums.PaymentStatus;
import cl.duoc.sportmedics.payment.entity.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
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
}
