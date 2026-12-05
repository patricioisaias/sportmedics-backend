package cl.sportmedics.membership.dto;

import java.time.LocalDate;

public record RenewMembershipRequest(
        Long planId,
        LocalDate startDate
) {
}
