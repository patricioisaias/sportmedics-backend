package cl.sportmedics.user;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.UserRole;
import cl.sportmedics.common.exception.BusinessRuleException;
import cl.sportmedics.common.exception.ConflictException;
import cl.sportmedics.security.service.CurrentUserProvider;
import cl.sportmedics.user.dto.ChangeUserStatusRequest;
import cl.sportmedics.user.dto.CreateUserRequest;
import cl.sportmedics.user.dto.UpdateUserRequest;
import cl.sportmedics.user.dto.UserResponse;
import cl.sportmedics.user.entity.User;
import cl.sportmedics.user.repository.UserRepository;
import cl.sportmedics.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CurrentUserProvider currentUserProvider;

    @Mock
    private AuditService auditService;

    @Mock
    private SessionRegistry sessionRegistry;

    private PasswordEncoder passwordEncoder;
    private UserService userService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        userService = new UserService(userRepository, passwordEncoder, currentUserProvider, auditService, sessionRegistry);
    }

    @Test
    void createHashesPasswordAndNormalizesUsername() {
        User actor = user(1L, "owner", UserRole.OWNER, true);
        when(userRepository.existsByUsername("nuevo.trainer")).thenReturn(false);
        when(currentUserProvider.getCurrentUser()).thenReturn(actor);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.setId(10L);
            return u;
        });

        UserResponse response = userService.create(
                new CreateUserRequest("  Nuevo.Trainer ", "Carlos Pérez", "SecretPass123!", UserRole.TRAINER)
        );

        assertThat(response.id()).isEqualTo(10L);
        assertThat(response.username()).isEqualTo("nuevo.trainer");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getPasswordHash()).isNotEqualTo("SecretPass123!");
        assertThat(passwordEncoder.matches("SecretPass123!", captor.getValue().getPasswordHash())).isTrue();

        verify(auditService).record(eq(actor), eq(AuditAction.USER_CREATED), eq("USER"), eq(10L), anyMap());
    }

    @Test
    void createRejectsDuplicateUsername() {
        when(userRepository.existsByUsername("owner")).thenReturn(true);

        assertThatThrownBy(() -> userService.create(
                new CreateUserRequest("OWNER", "Duplicado", "SecretPass123!", UserRole.TRAINER)
        )).isInstanceOf(ConflictException.class);
    }

    @Test
    void updatePreventsDemotingSoleActiveOwner() {
        User owner = user(1L, "owner", UserRole.OWNER, true);
        when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
        when(currentUserProvider.getCurrentUser()).thenReturn(owner);
        when(userRepository.countByRoleAndActiveTrue(UserRole.OWNER)).thenReturn(1L);

        assertThatThrownBy(() -> userService.update(1L, new UpdateUserRequest("Dueño", UserRole.TRAINER)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("único usuario OWNER activo");
    }

    @Test
    void changeStatusPreventsSelfDeactivation() {
        User owner = user(1L, "owner", UserRole.OWNER, true);
        when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
        when(currentUserProvider.getCurrentUser()).thenReturn(owner);

        assertThatThrownBy(() -> userService.changeStatus(1L, new ChangeUserStatusRequest(false)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("propia cuenta");
    }

    @Test
    void changeStatusPreventsDeactivatingSoleActiveOwner() {
        User soleOwner = user(1L, "owner", UserRole.OWNER, true);
        User otherActor = user(2L, "other_owner", UserRole.OWNER, true);
        when(userRepository.findById(1L)).thenReturn(Optional.of(soleOwner));
        when(currentUserProvider.getCurrentUser()).thenReturn(otherActor);
        when(userRepository.countByRoleAndActiveTrue(UserRole.OWNER)).thenReturn(1L);

        assertThatThrownBy(() -> userService.changeStatus(1L, new ChangeUserStatusRequest(false)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("único usuario OWNER activo");
    }

    private User user(Long id, String username, UserRole role, boolean active) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setFullName("Test " + username);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setRole(role);
        user.setActive(active);
        return user;
    }
}
