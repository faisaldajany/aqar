package sa.waslah.agent.billing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** @param affiliateId the marketer the code belongs to (they earn from the offices that use it), or null */
public record NewPromo(String code, String kind, Integer percentOff, BigDecimal amountOffSar, Integer trialDays,
                       Integer durationPeriods, List<String> plans, List<String> cycles, Boolean newCustomersOnly,
                       Integer maxRedemptions, LocalDate startsOn, LocalDate expiresOn, String note, UUID affiliateId) {
}
