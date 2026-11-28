package com.example.ads.campaign;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Full replacement of the editable fields. The advertiser cannot change. */
public record CampaignUpdateRequest(
        @NotBlank @Size(max = 120) String name,
        @NotNull CampaignObjective objective,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 15, fraction = 4) BigDecimal totalBudget,
        @DecimalMin(value = "0", inclusive = false) @Digits(integer = 15, fraction = 4) BigDecimal dailyBudget,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$", message = "must be a 3-letter uppercase currency code") String currency,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        /** Optional. When sent, it must equal the current version, otherwise the update is rejected with 409. */
        Long version) {
}
