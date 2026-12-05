package cl.sportmedics.user;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.UserRole;
import cl.sportmedics.user.bootstrap.OwnerBootstrapRunner;
import cl.sportmedics.user.entity.User;
import cl.sportmedics.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OwnerBootstrapRunnerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private AuditService auditService;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Test
    void createsInitialOwnerWhenNoneExistsAndCredentialsAreConfigured() {
        when(userRepository.existsByRole(UserRole.OWNER)).thenReturn(false);
        when(userRepository.existsByUsername("admin.sportmedics")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.setId(1L);
            return u;
        });

        OwnerBootstrapRunner runner = new OwnerBootstrapRunner(
                userRepository,
                passwordEncoder,
                auditService,
                " Admin.Sportmedics ",
                "StrongPass123!",
                "Dueño Inicial"
        );

        runner.run(new DefaultApplicationArguments());

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getUsername()).isEqualTo("admin.sportmedics");
        assertThat(saved.getFullName()).isEqualTo("Dueño Inicial");
        assertThat(saved.getRole()).isEqualTo(UserRole.OWNER);
        assertThat(saved.isActive()).isTrue();
        assertThat(saved.getPasswordHash()).isNotEqualTo("StrongPass123!");
        assertThat(passwordEncoder.matches("StrongPass123!", saved.getPasswordHash())).isTrue();

        verify(auditService).record(isNull(), eq(AuditAction.USER_CREATED), eq("USER"), eq(1L), anyMap());
    }

    @Test
    void skipsCreationWhenOwnerAlreadyExists() {
        when(userRepository.existsByRole(UserRole.OWNER)).thenReturn(true);

        OwnerBootstrapRunner runner = new OwnerBootstrapRunner(
                userRepository,
                passwordEncoder,
                auditService,
                "admin",
                "StrongPass123!",
                "Dueño"
        );

        runner.run(new DefaultApplicationArguments());

        verify(userRepository, never()).save(any());
        verify(auditService, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void skipsCreationWhenBootstrapVariablesAreMissing() {
        when(userRepository.existsByRole(UserRole.OWNER)).thenReturn(false);

        OwnerBootstrapRunner runner = new OwnerBootstrapRunner(
                userRepository,
                passwordEncoder,
                auditService,
                "",
                "",
                ""
        );

        runner.run(new DefaultApplicationArguments());

        verify(userRepository, never()).save(any());
    }

    @Test
    void throwsWhenBootstrapPasswordIsTooShort() {
        when(userRepository.existsByRole(UserRole.OWNER)).thenReturn(false);

        OwnerBootstrapRunner runner = new OwnerBootstrapRunner(
                userRepository,
                passwordEncoder,
                auditService,
                "admin",
                "short",
                "Dueño"
        );

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("al menos 8 caracteres");
    }
}
