package cl.sportmedics.security.service;

import cl.sportmedics.user.entity.User;
import cl.sportmedics.user.repository.UserRepository;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class CurrentUserProvider {

    private final UserRepository userRepository;

    public CurrentUserProvider(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public Optional<CustomUserDetails> getCurrentUserDetailsOptional() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return Optional.empty();
        }
        if (authentication.getPrincipal() instanceof CustomUserDetails details) {
            return Optional.of(details);
        }
        return Optional.empty();
    }

    public CustomUserDetails getCurrentUserDetails() {
        return getCurrentUserDetailsOptional()
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Usuario no autenticado"));
    }

    public User getCurrentUser() {
        CustomUserDetails details = getCurrentUserDetails();
        User user = userRepository.findById(details.getId())
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Usuario autenticado no existe"));
        if (!user.isActive()) {
            throw new DisabledException("La cuenta se encuentra desactivada");
        }
        return user;
    }

    public Optional<User> getCurrentUserOptional() {
        return getCurrentUserDetailsOptional()
                .flatMap(details -> userRepository.findById(details.getId()));
    }
}
