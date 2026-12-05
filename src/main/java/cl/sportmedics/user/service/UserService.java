package cl.sportmedics.user.service;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.UserRole;
import cl.sportmedics.common.exception.BusinessRuleException;
import cl.sportmedics.common.exception.ConflictException;
import cl.sportmedics.common.exception.ResourceNotFoundException;
import cl.sportmedics.security.service.CurrentUserProvider;
import cl.sportmedics.security.service.CustomUserDetails;
import cl.sportmedics.user.dto.ChangeUserStatusRequest;
import cl.sportmedics.user.dto.CreateUserRequest;
import cl.sportmedics.user.dto.ResetPasswordRequest;
import cl.sportmedics.user.dto.UpdateUserRequest;
import cl.sportmedics.user.dto.UserResponse;
import cl.sportmedics.user.entity.User;
import cl.sportmedics.user.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class UserService {

    private static final String ENTITY_NAME = "USER";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final CurrentUserProvider currentUserProvider;
    private final AuditService auditService;
    private final SessionRegistry sessionRegistry;

    public UserService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            CurrentUserProvider currentUserProvider,
            AuditService auditService,
            SessionRegistry sessionRegistry
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.currentUserProvider = currentUserProvider;
        this.auditService = auditService;
        this.sessionRegistry = sessionRegistry;
    }

    @Transactional(readOnly = true)
    public Page<UserResponse> findAll(Pageable pageable) {
        return userRepository.findAll(pageable).map(UserResponse::from);
    }

    @Transactional(readOnly = true)
    public UserResponse findById(Long id) {
        return UserResponse.from(getUserOrThrow(id));
    }

    @Transactional
    public UserResponse create(CreateUserRequest request) {
        String normalizedUsername = request.username().trim().toLowerCase();
        if (userRepository.existsByUsername(normalizedUsername)) {
            throw new ConflictException("Ya existe un usuario con el nombre: " + normalizedUsername);
        }

        User user = new User();
        user.setUsername(normalizedUsername);
        user.setFullName(request.fullName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(request.role());
        user.setActive(true);

        User saved = userRepository.save(user);

        User actor = currentUserProvider.getCurrentUser();
        auditService.record(actor, AuditAction.USER_CREATED, ENTITY_NAME, saved.getId(), Map.of(
                "username", saved.getUsername(),
                "role", saved.getRole().name()
        ));

        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse update(Long id, UpdateUserRequest request) {
        User target = getUserOrThrow(id);
        User actor = currentUserProvider.getCurrentUser();

        boolean demotingOwner = target.getRole() == UserRole.OWNER && request.role() != UserRole.OWNER;
        if (demotingOwner && target.isActive() && userRepository.countByRoleAndActiveTrue(UserRole.OWNER) <= 1) {
            throw new BusinessRuleException("No se puede cambiar el rol del único usuario OWNER activo");
        }

        String previousFullName = target.getFullName();
        UserRole previousRole = target.getRole();

        target.setFullName(request.fullName().trim());
        target.setRole(request.role());
        User saved = userRepository.save(target);

        if (previousRole != saved.getRole()) {
            expireUserSessions(saved);
        }

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("previousFullName", previousFullName);
        details.put("newFullName", saved.getFullName());
        details.put("previousRole", previousRole.name());
        details.put("newRole", saved.getRole().name());
        auditService.record(actor, AuditAction.USER_UPDATED, ENTITY_NAME, saved.getId(), details);

        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse changeStatus(Long id, ChangeUserStatusRequest request) {
        User target = getUserOrThrow(id);
        User actor = currentUserProvider.getCurrentUser();
        boolean newActive = request.active();

        if (!newActive && target.getId().equals(actor.getId())) {
            throw new BusinessRuleException("No puedes desactivar tu propia cuenta");
        }
        if (!newActive && target.getRole() == UserRole.OWNER && target.isActive()
                && userRepository.countByRoleAndActiveTrue(UserRole.OWNER) <= 1) {
            throw new BusinessRuleException("No se puede desactivar al único usuario OWNER activo");
        }

        boolean previousActive = target.isActive();
        target.setActive(newActive);
        User saved = userRepository.save(target);

        if (!newActive) {
            expireUserSessions(saved);
        }

        auditService.record(actor, AuditAction.USER_STATUS_CHANGED, ENTITY_NAME, saved.getId(), Map.of(
                "previousActive", previousActive,
                "newActive", newActive
        ));

        return UserResponse.from(saved);
    }

    @Transactional
    public void resetPassword(Long id, ResetPasswordRequest request) {
        User target = getUserOrThrow(id);
        User actor = currentUserProvider.getCurrentUser();

        target.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(target);
        expireUserSessions(target);

        auditService.record(actor, AuditAction.USER_UPDATED, ENTITY_NAME, target.getId(), Map.of(
                "passwordReset", true
        ));
    }

    private User getUserOrThrow(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario", id));
    }

    private void expireUserSessions(User user) {
        CustomUserDetails key = CustomUserDetails.from(user);
        for (SessionInformation info : sessionRegistry.getAllSessions(key, false)) {
            info.expireNow();
        }
    }
}
