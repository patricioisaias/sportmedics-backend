package cl.sportmedics.membership.dto;

import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.membership.entity.Membership;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record MembershipResponse(
        Long id,
        Long studentId,
        String studentFullName,
        Long planId,
        String planNameSnapshot,
        LocalDate startDate,
        LocalDate endDate,
        Integer durationDays,
        BigDecimal price,
        BigDecimal paidAmount,
        BigDecimal balance,
        MembershipStatus status,
        Long createdById,
        String createdByName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static MembershipResponse from(
            Membership membership,
            MembershipStatus effectiveStatus,
            BigDecimal paidAmount
    ) {
        BigDecimal safePrice = membership.getPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal safePaid = (paidAmount != null ? paidAmount : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal balance = safePrice.subtract(safePaid).setScale(2, RoundingMode.HALF_UP);

        return new MembershipResponse(
                membership.getId(),
                membership.getStudent().getId(),
                membership.getStudent().getFirstName() + " " + membership.getStudent().getLastName(),
                membership.getPlan().getId(),
                membership.getPlanNameSnapshot(),
                membership.getStartDate(),
                membership.getEndDate(),
                membership.getDurationDays(),
                safePrice,
                safePaid,
                balance,
                effectiveStatus,
                membership.getCreatedBy().getId(),
                membership.getCreatedBy().getFullName(),
                membership.getCreatedAt(),
                membership.getUpdatedAt()
        );
    }
}
