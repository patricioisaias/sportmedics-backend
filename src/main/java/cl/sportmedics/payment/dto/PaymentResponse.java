package cl.sportmedics.payment.dto;

import cl.sportmedics.common.enums.PaymentMethod;
import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.common.enums.PaymentType;
import cl.sportmedics.payment.entity.Payment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record PaymentResponse(
        Long id,
        PaymentType type,
        PaymentStatus status,
        BigDecimal amount,
        PaymentMethod method,
        LocalDateTime paidAt,
        LocalDate validOn,
        String description,
        Long studentId,
        String studentFullName,
        Long membershipId,
        String membershipPlanName,
        Long dailyPassPlanId,
        String dailyPassPlanName,
        Long registeredById,
        String registeredByName,
        LocalDateTime voidedAt,
        Long voidedById,
        String voidedByName,
        String voidReason,
        LocalDateTime createdAt
) {
    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getType(),
                payment.getStatus(),
                payment.getAmount().setScale(2, RoundingMode.HALF_UP),
                payment.getMethod(),
                payment.getPaidAt(),
                payment.getValidOn(),
                payment.getDescription(),
                payment.getStudent() != null ? payment.getStudent().getId() : null,
                payment.getStudent() != null
                        ? payment.getStudent().getFirstName() + " " + payment.getStudent().getLastName()
                        : null,
                payment.getMembership() != null ? payment.getMembership().getId() : null,
                payment.getMembership() != null ? payment.getMembership().getPlanNameSnapshot() : null,
                payment.getDailyPassPlan() != null ? payment.getDailyPassPlan().getId() : null,
                payment.getDailyPassPlan() != null ? payment.getDailyPassPlan().getName() : null,
                payment.getRegisteredBy().getId(),
                payment.getRegisteredBy().getFullName(),
                payment.getVoidedAt(),
                payment.getVoidedBy() != null ? payment.getVoidedBy().getId() : null,
                payment.getVoidedBy() != null ? payment.getVoidedBy().getFullName() : null,
                payment.getVoidReason(),
                payment.getCreatedAt()
        );
    }
}
