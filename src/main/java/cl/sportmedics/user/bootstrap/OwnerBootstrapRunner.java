package cl.sportmedics.user.bootstrap;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.enums.UserRole;
import cl.sportmedics.user.entity.User;
import cl.sportmedics.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.regex.Pattern;

@Component
public class OwnerBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(OwnerBootstrapRunner.class);
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{3,50}$");
    private static final int MIN_PASSWORD_LENGTH = 8;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final String bootstrapUsername;
    private final String bootstrapPassword;
    private final String bootstrapFullName;

    public OwnerBootstrapRunner(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuditService auditService,
            @Value("${app.bootstrap.owner.username:}") String bootstrapUsername,
            @Value("${app.bootstrap.owner.password:}") String bootstrapPassword,
            @Value("${app.bootstrap.owner.full-name:Administrador Sportmedics}") String bootstrapFullName
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.bootstrapUsername = bootstrapUsername;
        this.bootstrapPassword = bootstrapPassword;
        this.bootstrapFullName = bootstrapFullName;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.existsByRole(UserRole.OWNER)) {
            log.debug("Ya existe al menos un usuario OWNER; se omite bootstrap inicial.");
            return;
        }

        boolean hasUsername = bootstrapUsername != null && !bootstrapUsername.isBlank();
        boolean hasPassword = bootstrapPassword != null && !bootstrapPassword.isBlank();

        if (!hasUsername || !hasPassword) {
            log.warn("No existe ningún usuario OWNER en la base de datos y las variables "
                    + "BOOTSTRAP_OWNER_USERNAME / BOOTSTRAP_OWNER_PASSWORD no están configuradas.");
            return;
        }

        String normalizedUsername = bootstrapUsername.trim().toLowerCase();
        if (!USERNAME_PATTERN.matcher(normalizedUsername).matches()) {
            throw new IllegalStateException(
                    "BOOTSTRAP_OWNER_USERNAME debe tener entre 3 y 50 caracteres válidos (letras, números, '.', '_' o '-')");
        }
        if (bootstrapPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "BOOTSTRAP_OWNER_PASSWORD debe tener al menos " + MIN_PASSWORD_LENGTH + " caracteres");
        }

        if (userRepository.existsByUsername(normalizedUsername)) {
            log.warn("No se pudo ejecutar bootstrap del OWNER: ya existe un usuario con username '{}'.", normalizedUsername);
            return;
        }

        String fullName = (bootstrapFullName == null || bootstrapFullName.isBlank())
                ? "Administrador Sportmedics"
                : bootstrapFullName.trim();

        User owner = new User();
        owner.setUsername(normalizedUsername);
        owner.setFullName(fullName);
        owner.setPasswordHash(passwordEncoder.encode(bootstrapPassword));
        owner.setRole(UserRole.OWNER);
        owner.setActive(true);

        User saved = userRepository.save(owner);

        auditService.record(null, AuditAction.USER_CREATED, "USER", saved.getId(), Map.of(
                "username", saved.getUsername(),
                "role", saved.getRole().name(),
                "bootstrap", true
        ));

        log.info("Usuario OWNER inicial creado mediante bootstrap seguro: '{}'", saved.getUsername());
    }
}
