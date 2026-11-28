package com.example.ads.campaign;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record CampaignResponse(
        Long id,
        Long advertiserId,
        String name,
        CampaignObjective objective,
        CampaignStatus status,
        BigDecimal totalBudget,
        BigDecimal dailyBudget,
        String currency,
        LocalDate startDate,
        LocalDate endDate,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Long version) {

    public static CampaignResponse from(Campaign c) {
        return new CampaignResponse(c.getId(), c.getAdvertiserId(), c.getName(), c.getObjective(), c.getStatus(),
                c.getTotalBudget(), c.getDailyBudget(), c.getCurrency(), c.getStartDate(), c.getEndDate(),
                c.getCreatedAt(), c.getUpdatedAt(), c.getVersion());
    }
}
