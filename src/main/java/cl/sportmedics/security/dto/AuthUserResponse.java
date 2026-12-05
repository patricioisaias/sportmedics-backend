package cl.sportmedics.security.dto;

import cl.sportmedics.common.enums.UserRole;
import cl.sportmedics.user.entity.User;

public record AuthUserResponse(
        Long id,
        String username,
        String fullName,
        UserRole role,
        boolean active
) {
    public static AuthUserResponse from(User user) {
        return new AuthUserResponse(
                user.getId(),
                user.getUsername(),
                user.getFullName(),
                user.getRole(),
                user.isActive()
        );
    }
}
