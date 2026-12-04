package cl.duoc.sportmedics.daily_pass.repository;

import cl.duoc.sportmedics.daily_pass.entity.DailyPassPlan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DailyPassPlanRepository extends JpaRepository<DailyPassPlan, Long> {

    List<DailyPassPlan> findByActiveTrueOrderByNameAsc();

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
