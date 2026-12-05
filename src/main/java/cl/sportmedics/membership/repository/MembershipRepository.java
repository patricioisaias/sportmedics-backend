package cl.sportmedics.membership.repository;

import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.membership.entity.Membership;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface MembershipRepository extends JpaRepository<Membership, Long> {

    List<Membership> findByStudentIdOrderByStartDateDesc(Long studentId);

    Page<Membership> findByStatus(MembershipStatus status, Pageable pageable);

    List<Membership> findByStatusAndEndDateBetweenOrderByEndDateAsc(
            MembershipStatus status,
            LocalDate from,
            LocalDate to
    );
}
