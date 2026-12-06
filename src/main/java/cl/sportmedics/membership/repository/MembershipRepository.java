package cl.sportmedics.membership.repository;

import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.membership.entity.Membership;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MembershipRepository extends JpaRepository<Membership, Long>, JpaSpecificationExecutor<Membership> {

    @Override
    @EntityGraph(attributePaths = {"student", "plan", "createdBy"})
    Page<Membership> findAll(Specification<Membership> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"student", "plan", "createdBy"})
    Optional<Membership> findDetailedById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT m
            FROM Membership m
            JOIN FETCH m.student
            JOIN FETCH m.plan
            WHERE m.id = :id
            """)
    Optional<Membership> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {"student", "plan", "createdBy"})
    List<Membership> findByStudentIdOrderByStartDateDesc(Long studentId);

    @EntityGraph(attributePaths = {"student", "plan"})
    List<Membership> findByStudentIdInOrderByEndDateDesc(Collection<Long> studentIds);

    Page<Membership> findByStatus(MembershipStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"student", "plan", "createdBy"})
    List<Membership> findByStatusAndEndDateBetweenOrderByEndDateAsc(
            MembershipStatus status,
            LocalDate from,
            LocalDate to
    );

    @Query("""
            SELECT COUNT(m) > 0
            FROM Membership m
            WHERE m.student.id = :studentId
              AND m.status = cl.sportmedics.common.enums.MembershipStatus.ACTIVE
              AND m.startDate <= :endDate
              AND m.endDate >= :startDate
            """)
    boolean existsOverlappingActiveMembership(
            @Param("studentId") Long studentId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );

    @Query("""
            SELECT COUNT(m)
            FROM Membership m
            WHERE m.status = cl.sportmedics.common.enums.MembershipStatus.ACTIVE
              AND m.endDate >= :today
            """)
    long countEffectiveActive(@Param("today") LocalDate today);

    @Query("""
            SELECT COUNT(m)
            FROM Membership m
            WHERE m.status = cl.sportmedics.common.enums.MembershipStatus.EXPIRED
               OR (m.status = cl.sportmedics.common.enums.MembershipStatus.ACTIVE AND m.endDate < :today)
            """)
    long countEffectiveExpired(@Param("today") LocalDate today);

    @Query("""
            SELECT COUNT(m)
            FROM Membership m
            WHERE m.status = cl.sportmedics.common.enums.MembershipStatus.ACTIVE
              AND m.endDate BETWEEN :from AND :to
            """)
    long countExpiringBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query(value = """
            SELECT
                COALESCE(SUM(CASE WHEN (m.price - COALESCE(p.paid_total, 0)) > 0
                                  THEN (m.price - COALESCE(p.paid_total, 0))
                                  ELSE 0 END), 0) AS pending_balance,
                COALESCE(SUM(CASE WHEN (m.price - COALESCE(p.paid_total, 0)) > 0
                                  THEN 1
                                  ELSE 0 END), 0) AS pending_count
            FROM memberships m
            LEFT JOIN (
                SELECT membership_id, SUM(amount) AS paid_total
                FROM payments
                WHERE status = 'VALID' AND membership_id IS NOT NULL
                GROUP BY membership_id
            ) p ON p.membership_id = m.id
            WHERE m.status <> 'CANCELLED'
            """, nativeQuery = true)
    List<Object[]> summarizePendingBalances();
}
