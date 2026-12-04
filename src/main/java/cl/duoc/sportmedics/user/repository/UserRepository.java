package cl.duoc.sportmedics.user.repository;

import cl.duoc.sportmedics.common.enums.UserRole;
import cl.duoc.sportmedics.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByRole(UserRole role);
}
