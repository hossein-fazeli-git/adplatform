package com.example.ads.campaign;

import com.example.ads.common.ApiFieldError;
import com.example.ads.common.ConflictException;
import com.example.ads.common.NotFoundException;
import com.example.ads.common.RequestValidationException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CampaignService {

    private static final int MONEY_SCALE = 4;

    /** Allowed status changes through PATCH. DELETED is only reachable through DELETE. */
    private static final Map<CampaignStatus, Set<CampaignStatus>> TRANSITIONS = new EnumMap<>(CampaignStatus.class);

    static {
        TRANSITIONS.put(CampaignStatus.DRAFT, EnumSet.of(CampaignStatus.ACTIVE));
        TRANSITIONS.put(CampaignStatus.ACTIVE, EnumSet.of(CampaignStatus.PAUSED, CampaignStatus.ENDED));
        TRANSITIONS.put(CampaignStatus.PAUSED, EnumSet.of(CampaignStatus.ACTIVE, CampaignStatus.ENDED));
        TRANSITIONS.put(CampaignStatus.ENDED, EnumSet.noneOf(CampaignStatus.class));
        TRANSITIONS.put(CampaignStatus.DELETED, EnumSet.noneOf(CampaignStatus.class));
    }

    private final CampaignRepository repository;
    private final Clock clock;

    public CampaignService(CampaignRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public Campaign create(CampaignCreateRequest r) {
        validateCrossFields(r.totalBudget(), r.dailyBudget(), r.startDate(), r.endDate());
        String name = r.name().trim();
        if (repository.existsByAdvertiserIdAndNameIgnoreCaseAndStatusNot(
                r.advertiserId(), name, CampaignStatus.DELETED)) {
            throw new ConflictException("A campaign named '" + name + "' already exists for this advertiser");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        Campaign c = new Campaign();
        c.setAdvertiserId(r.advertiserId());
        c.setName(name);
        c.setObjective(r.objective());
        c.setStatus(CampaignStatus.DRAFT);
        c.setTotalBudget(scale(r.totalBudget()));
        c.setDailyBudget(scale(r.dailyBudget()));
        c.setCurrency(r.currency());
        c.setStartDate(r.startDate());
        c.setEndDate(r.endDate());
        c.setCreatedAt(now);
        c.setUpdatedAt(now);
        return repository.saveAndFlush(c);
    }

    @Transactional(readOnly = true)
    public Campaign get(Long id) {
        return findVisible(id);
    }

    @Transactional(readOnly = true)
    public Page<Campaign> list(CampaignStatus status, Long advertiserId, int page, int size) {
        Specification<Campaign> spec = (root, query, cb) -> cb.notEqual(root.get("status"), CampaignStatus.DELETED);
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (advertiserId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("advertiserId"), advertiserId));
        }
        return repository.findAll(spec, PageRequest.of(page, size, Sort.by("id").ascending()));
    }

    @Transactional
    public Campaign update(Long id, CampaignUpdateRequest r) {
        Campaign c = findVisible(id);
        if (c.getStatus() == CampaignStatus.ENDED) {
            throw new ConflictException("Ended campaigns cannot be edited");
        }
        if (r.version() != null && !r.version().equals(c.getVersion())) {
            throw new ConflictException("Stale version: expected " + c.getVersion() + " but got " + r.version());
        }
        validateCrossFields(r.totalBudget(), r.dailyBudget(), r.startDate(), r.endDate());
        String name = r.name().trim();
        if (repository.existsByAdvertiserIdAndNameIgnoreCaseAndStatusNotAndIdNot(
                c.getAdvertiserId(), name, CampaignStatus.DELETED, c.getId())) {
            throw new ConflictException("A campaign named '" + name + "' already exists for this advertiser");
        }
        c.setName(name);
        c.setObjective(r.objective());
        c.setTotalBudget(scale(r.totalBudget()));
        c.setDailyBudget(scale(r.dailyBudget()));
        c.setCurrency(r.currency());
        c.setStartDate(r.startDate());
        c.setEndDate(r.endDate());
        c.setUpdatedAt(LocalDateTime.now(clock));
        return repository.saveAndFlush(c);
    }

    @Transactional
    public Campaign changeStatus(Long id, CampaignStatus target) {
        Campaign c = findVisible(id);
        if (target == CampaignStatus.DELETED) {
            throw new ConflictException("Use DELETE to remove a campaign");
        }
        if (!TRANSITIONS.get(c.getStatus()).contains(target)) {
            throw new ConflictException("Cannot change status from " + c.getStatus() + " to " + target);
        }
        if (target == CampaignStatus.ACTIVE && c.getEndDate().isBefore(LocalDate.now(clock))) {
            throw new ConflictException("Cannot activate a campaign whose end date has passed");
        }
        c.setStatus(target);
        c.setUpdatedAt(LocalDateTime.now(clock));
        return repository.saveAndFlush(c);
    }

    /** Soft delete: the row stays with status DELETED and disappears from the API. */
    @Transactional
    public void delete(Long id) {
        Campaign c = findVisible(id);
        c.setStatus(CampaignStatus.DELETED);
        c.setUpdatedAt(LocalDateTime.now(clock));
        repository.saveAndFlush(c);
    }

    private Campaign findVisible(Long id) {
        return repository.findById(id)
                .filter(c -> c.getStatus() != CampaignStatus.DELETED)
                .orElseThrow(() -> new NotFoundException("Campaign " + id + " not found"));
    }

    private void validateCrossFields(BigDecimal total, BigDecimal daily, LocalDate start, LocalDate end) {
        List<ApiFieldError> errors = new ArrayList<>();
        if (daily != null && total != null && daily.compareTo(total) > 0) {
            errors.add(new ApiFieldError("dailyBudget", "must not exceed totalBudget"));
        }
        if (start != null && end != null && !end.isAfter(start)) {
            errors.add(new ApiFieldError("endDate", "must be after startDate"));
        }
        if (!errors.isEmpty()) {
            throw new RequestValidationException("Validation failed", errors);
        }
    }

    private static BigDecimal scale(BigDecimal value) {
        return value == null ? null : value.setScale(MONEY_SCALE);
    }
}
