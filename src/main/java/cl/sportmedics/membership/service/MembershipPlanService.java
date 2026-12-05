package cl.sportmedics.membership.service;

import cl.sportmedics.audit.service.AuditService;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.exception.ConflictException;
import cl.sportmedics.common.exception.ResourceNotFoundException;
import cl.sportmedics.membership.dto.ChangeMembershipPlanStatusRequest;
import cl.sportmedics.membership.dto.CreateMembershipPlanRequest;
import cl.sportmedics.membership.dto.MembershipPlanResponse;
import cl.sportmedics.membership.dto.UpdateMembershipPlanRequest;
import cl.sportmedics.membership.entity.MembershipPlan;
import cl.sportmedics.membership.repository.MembershipPlanRepository;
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
public class MembershipPlanService {

    private static final String ENTITY_NAME = "MEMBERSHIP_PLAN";

    private final MembershipPlanRepository membershipPlanRepository;
    private final CurrentUserProvider currentUserProvider;
    private final AuditService auditService;

    public MembershipPlanService(
            MembershipPlanRepository membershipPlanRepository,
            CurrentUserProvider currentUserProvider,
            AuditService auditService
    ) {
        this.membershipPlanRepository = membershipPlanRepository;
        this.currentUserProvider = currentUserProvider;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<MembershipPlanResponse> findAll(boolean activeOnly) {
        List<MembershipPlan> plans = activeOnly
                ? membershipPlanRepository.findByActiveTrueOrderByNameAsc()
                : membershipPlanRepository.findAll(Sort.by(Sort.Direction.ASC, "name"));
        return plans.stream().map(MembershipPlanResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public MembershipPlanResponse findById(Long id) {
        return MembershipPlanResponse.from(getPlanOrThrow(id));
    }

    @Transactional
    public MembershipPlanResponse create(CreateMembershipPlanRequest request) {
        String normalizedName = request.name().trim();
        if (membershipPlanRepository.existsByNameIgnoreCase(normalizedName)) {
            throw new ConflictException("Ya existe un plan de membresía con el nombre: " + normalizedName);
        }

        MembershipPlan plan = new MembershipPlan();
        plan.setName(normalizedName);
        plan.setDescription(normalizeOptionalText(request.description()));
        plan.setDurationDays(request.durationDays());
        plan.setPrice(request.price().setScale(2, RoundingMode.HALF_UP));
        plan.setActive(true);

        MembershipPlan saved = membershipPlanRepository.save(plan);

        User actor = currentUserProvider.getCurrentUser();
        auditService.record(actor, AuditAction.MEMBERSHIP_PLAN_CREATED, ENTITY_NAME, saved.getId(), Map.of(
                "name", saved.getName(),
                "durationDays", saved.getDurationDays(),
                "price", saved.getPrice().toPlainString()
        ));

        return MembershipPlanResponse.from(saved);
    }

    @Transactional
    public MembershipPlanResponse update(Long id, UpdateMembershipPlanRequest request) {
        MembershipPlan plan = getPlanOrThrow(id);
        String normalizedName = request.name().trim();
        if (membershipPlanRepository.existsByNameIgnoreCaseAndIdNot(normalizedName, id)) {
            throw new ConflictException("Ya existe otro plan de membresía con el nombre: " + normalizedName);
        }

        String previousName = plan.getName();
        Integer previousDurationDays = plan.getDurationDays();
        String previousPrice = plan.getPrice().toPlainString();

        plan.setName(normalizedName);
        plan.setDescription(normalizeOptionalText(request.description()));
        plan.setDurationDays(request.durationDays());
        plan.setPrice(request.price().setScale(2, RoundingMode.HALF_UP));

        MembershipPlan saved = membershipPlanRepository.save(plan);

        User actor = currentUserProvider.getCurrentUser();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("previousName", previousName);
        details.put("newName", saved.getName());
        details.put("previousDurationDays", previousDurationDays);
        details.put("newDurationDays", saved.getDurationDays());
        details.put("previousPrice", previousPrice);
        details.put("newPrice", saved.getPrice().toPlainString());
        auditService.record(actor, AuditAction.MEMBERSHIP_PLAN_UPDATED, ENTITY_NAME, saved.getId(), details);

        return MembershipPlanResponse.from(saved);
    }

    @Transactional
    public MembershipPlanResponse changeStatus(Long id, ChangeMembershipPlanStatusRequest request) {
        MembershipPlan plan = getPlanOrThrow(id);
        boolean previousActive = plan.isActive();
        boolean newActive = request.active();

        plan.setActive(newActive);
        MembershipPlan saved = membershipPlanRepository.save(plan);

        User actor = currentUserProvider.getCurrentUser();
        auditService.record(actor, AuditAction.MEMBERSHIP_PLAN_UPDATED, ENTITY_NAME, saved.getId(), Map.of(
                "name", saved.getName(),
                "previousActive", previousActive,
                "newActive", newActive
        ));

        return MembershipPlanResponse.from(saved);
    }

    private MembershipPlan getPlanOrThrow(Long id) {
        return membershipPlanRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plan de membresía", id));
    }

    private String normalizeOptionalText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.trim();
    }
}
