package sa.waslah.agent.billing;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.common.Riyadh;

/** A code's settings, checked and normalized; shared by create and edit. */
record PromoTerms(String code, Promo.Kind kind, Integer percent, Long amount, Integer trial, Integer duration,
                      List<String> plans, List<String> cycles, boolean newOnly, Integer max, Instant starts, Instant expires,
                      String note) {
    static PromoTerms of(NewPromo n) {
        if (n == null) throw ApiException.badRequest("bad_promo", "بيانات الكود ناقصة.");
        String code = Promo.normalize(n.code());
        if (!code.matches("[A-Z0-9_-]{3,32}")) {
            throw ApiException.badRequest("bad_code", "الكود من 3 إلى 32 حرفاً إنجليزياً أو رقماً (بدون مسافات).");
        }
        Promo.Kind kind = Arrays.stream(Promo.Kind.values()).filter(k -> k.name().equals(n.kind())).findFirst()
                .orElseThrow(() -> ApiException.badRequest("bad_kind", "اختر نوع الكود."));
        Integer percent = null, trial = null;
        Long amount = null;
        switch (kind) {
            case PERCENT -> {
                if (n.percentOff() == null || n.percentOff() < 1 || n.percentOff() > 100) {
                    throw ApiException.badRequest("bad_percent", "نسبة الخصم من 1 إلى 100.");
                }
                percent = n.percentOff();
            }
            case FIXED -> {
                if (n.amountOffSar() == null || n.amountOffSar().signum() <= 0) {
                    throw ApiException.badRequest("bad_amount", "اكتب مبلغ الخصم بالريال.");
                }
                amount = Money.halalas(n.amountOffSar());
            }
            case TRIAL_DAYS -> {
                if (n.trialDays() == null || n.trialDays() < 1 || n.trialDays() > 180) {
                    throw ApiException.badRequest("bad_days", "أيام التجربة الإضافية من 1 إلى 180.");
                }
                trial = n.trialDays();
            }
        }
        Integer duration = kind == Promo.Kind.TRIAL_DAYS ? null : n.durationPeriods();
        if (duration != null && (duration < 1 || duration > 36)) {
            throw ApiException.badRequest("bad_duration", "عدد الدفعات المخصومة من 1 إلى 36، أو اتركه فارغاً لكل الدفعات.");
        }
        List<String> plans = n.plans() == null ? List.of() : n.plans().stream().filter(p -> p != null && !p.isBlank()).toList();
        for (String p : plans) {
            try {
                PlanLimits.Plan.valueOf(p);
            } catch (IllegalArgumentException e) {
                throw ApiException.badRequest("bad_plan", "باقة غير معروفة: " + p);
            }
        }
        List<String> cycles = n.cycles() == null ? List.of() : n.cycles().stream().filter(c -> c != null && !c.isBlank()).toList();
        cycles.forEach(Cycle::of);
        if (n.maxRedemptions() != null && n.maxRedemptions() < 1) {
            throw ApiException.badRequest("bad_max", "عدد الاستخدامات 1 أو أكثر، أو اتركه فارغاً.");
        }
        Instant starts = n.startsOn() == null ? null : n.startsOn().atStartOfDay(Riyadh.ZONE).toInstant();
        Instant expires = n.expiresOn() == null ? null : n.expiresOn().plusDays(1).atStartOfDay(Riyadh.ZONE).toInstant();
        if (starts != null && expires != null && !expires.isAfter(starts)) {
            throw ApiException.badRequest("bad_dates", "تاريخ الانتهاء بعد تاريخ البداية.");
        }
        return new PromoTerms(code, kind, percent, amount, trial, duration, plans, cycles,
                n.newCustomersOnly() == null || n.newCustomersOnly(), n.maxRedemptions(), starts, expires,
                n.note() == null || n.note().isBlank() ? null : n.note().trim());
    }
}
