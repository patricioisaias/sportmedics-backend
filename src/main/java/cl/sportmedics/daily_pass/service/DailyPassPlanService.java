package cl.sportmedics.daily_pass.service;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.exception.ConflictException;
import cl.sportmedics.common.exception.ResourceNotFoundException;
import cl.sportmedics.daily_pass.dto.ChangeDailyPassPlanStatusRequest;
import cl.sportmedics.daily_pass.dto.CreateDailyPassPlanRequest;
import cl.sportmedics.daily_pass.dto.DailyPassPlanResponse;
import cl.sportmedics.daily_pass.dto.UpdateDailyPassPlanRequest;
import cl.sportmedics.daily_pass.entity.DailyPassPlan;
import cl.sportmedics.daily_pass.repository.DailyPassPlanRepository;
import cl.sportmedics.security.service.CurrentUserProvider;
import cl.sportmedics.user.entity.User;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class DailyPassPlanService {

    private static final String ENTITY_NAME = "DAILY_PASS_PLAN";

    private final DailyPassPlanRepository dailyPassPlanRepository;
    private final CurrentUserProvider currentUserProvider;
    private final AuditService auditService;

    public DailyPassPlanService(
            DailyPassPlanRepository dailyPassPlanRepository,
            CurrentUserProvider currentUserProvider,
            AuditService auditService
    ) {
        this.dailyPassPlanRepository = dailyPassPlanRepository;
        this.currentUserProvider = currentUserProvider;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<DailyPassPlanResponse> findAll(boolean activeOnly) {
        List<DailyPassPlan> plans = activeOnly
                ? dailyPassPlanRepository.findByActiveTrueOrderByNameAsc()
                : dailyPassPlanRepository.findAll(Sort.by(Sort.Direction.ASC, "name"));
        return plans.stream().map(DailyPassPlanResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public DailyPassPlanResponse findById(Long id) {
        return DailyPassPlanResponse.from(getPlanOrThrow(id));
    }

    @Transactional
    public DailyPassPlanResponse create(CreateDailyPassPlanRequest request) {
        String normalizedName = request.name().trim();
        if (dailyPassPlanRepository.existsByNameIgnoreCase(normalizedName)) {
            throw new ConflictException("Ya existe un plan de pase diario con el nombre: " + normalizedName);
        }

        DailyPassPlan plan = new DailyPassPlan();
        plan.setName(normalizedName);
        plan.setDescription(normalizeOptionalText(request.description()));
        plan.setPrice(request.price().setScale(2, RoundingMode.HALF_UP));
        plan.setActive(true);

        DailyPassPlan saved = dailyPassPlanRepository.save(plan);

        User actor = currentUserProvider.getCurrentUser();
        auditService.record(actor, AuditAction.DAILY_PASS_PLAN_CREATED, ENTITY_NAME, saved.getId(), Map.of(
                "name", saved.getName(),
                "price", saved.getPrice().toPlainString()
        ));

        return DailyPassPlanResponse.from(saved);
    }

    @Transactional
    public DailyPassPlanResponse update(Long id, UpdateDailyPassPlanRequest request) {
        DailyPassPlan plan = getPlanOrThrow(id);
        String normalizedName = request.name().trim();
        if (dailyPassPlanRepository.existsByNameIgnoreCaseAndIdNot(normalizedName, id)) {
            throw new ConflictException("Ya existe otro plan de pase diario con el nombre: " + normalizedName);
        }

        String previousName = plan.getName();
        String previousPrice = plan.getPrice().toPlainString();

        plan.setName(normalizedName);
        plan.setDescription(normalizeOptionalText(request.description()));
        plan.setPrice(request.price().setScale(2, RoundingMode.HALF_UP));

        DailyPassPlan saved = dailyPassPlanRepository.save(plan);

        User actor = currentUserProvider.getCurrentUser();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("previousName", previousName);
        details.put("newName", saved.getName());
        details.put("previousPrice", previousPrice);
        details.put("newPrice", saved.getPrice().toPlainString());
        auditService.record(actor, AuditAction.DAILY_PASS_PLAN_UPDATED, ENTITY_NAME, saved.getId(), details);

        return DailyPassPlanResponse.from(saved);
    }

    @Transactional
    public DailyPassPlanResponse changeStatus(Long id, ChangeDailyPassPlanStatusRequest request) {
        DailyPassPlan plan = getPlanOrThrow(id);
        boolean previousActive = plan.isActive();
        boolean newActive = request.active();

        plan.setActive(newActive);
        DailyPassPlan saved = dailyPassPlanRepository.save(plan);

        User actor = currentUserProvider.getCurrentUser();
        auditService.record(actor, AuditAction.DAILY_PASS_PLAN_UPDATED, ENTITY_NAME, saved.getId(), Map.of(
                "name", saved.getName(),
                "previousActive", previousActive,
                "newActive", newActive
        ));

        return DailyPassPlanResponse.from(saved);
    }

    private DailyPassPlan getPlanOrThrow(Long id) {
        return dailyPassPlanRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plan de pase diario", id));
    }

    private String normalizeOptionalText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.trim();
    }
}
