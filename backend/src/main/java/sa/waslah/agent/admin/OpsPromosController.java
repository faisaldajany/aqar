package sa.waslah.agent.admin;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.billing.NewPromo;
import sa.waslah.agent.billing.Promo;
import sa.waslah.agent.billing.PromoCodes;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;

/** Promo codes, for the Hidaa team. */
@RestController
class OpsPromosController {

    public record Active(Boolean active) {
    }

    private final PromoCodes codes;
    private final OpsAudit audit;

    OpsPromosController(PromoCodes codes, OpsAudit audit) {
        this.codes = codes;
        this.audit = audit;
    }

    @GetMapping("/api/ops/promos")
    List<Map<String, Object>> promoList() {
        return codes.list().stream().map(OpsPromosController::promoView).toList();
    }

    @PostMapping("/api/ops/promos")
    Map<String, Object> promoCreate(@RequestBody NewPromo n) {
        if (n == null) throw ApiException.badRequest("bad_promo", "بيانات الكود ناقصة.");
        Promo p = codes.create(n);
        audit.record("PROMO_CREATED", null, p.code(), p.summary());
        return promoView(p);
    }

    @PutMapping("/api/ops/promos/{id}")
    Map<String, Object> promoUpdate(@PathVariable UUID id, @RequestBody NewPromo n) {
        Promo p = codes.update(id, n);
        audit.record("PROMO_UPDATED", null, p.code(), p.summary());
        return promoView(p);
    }

    @PostMapping("/api/ops/promos/{id}/active")
    Map<String, Object> promoActive(@PathVariable UUID id, @RequestBody Active a) {
        boolean on = a != null && Boolean.TRUE.equals(a.active());
        codes.setActive(id, on);
        audit.record(on ? "PROMO_ON" : "PROMO_OFF", null, id.toString(), null);
        return Map.of("id", id, "active", on);
    }

    static Map<String, Object> promoView(Promo p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.id());
        m.put("code", p.code());
        m.put("kind", p.kind());
        m.put("summary", p.summary());
        m.put("redemptions", p.redemptions());
        m.put("maxRedemptions", p.maxRedemptions());
        m.put("newCustomersOnly", p.newCustomersOnly());
        m.put("startsAt", p.startsAt() == null ? null : p.startsAt().toString());
        m.put("expiresAt", p.expiresAt() == null ? null : p.expiresAt().toString());
        m.put("active", p.active());
        m.put("note", p.note());
        m.put("createdAt", p.createdAt().toString());
        m.put("affiliateId", p.affiliateId());
        // What the edit form needs, and the dates as the team typed them (the last day is inclusive).
        m.put("percentOff", p.percentOff());
        m.put("amountOffHalalas", p.amountOffHalalas());
        m.put("trialDays", p.trialDays());
        m.put("durationPeriods", p.durationPeriods());
        m.put("plans", p.plans());
        m.put("cycles", p.cycles());
        m.put("startsOn", p.startsAt() == null ? null : p.startsAt().atZone(Riyadh.ZONE).toLocalDate().toString());
        m.put("expiresOn", p.expiresAt() == null ? null : p.expiresAt().atZone(Riyadh.ZONE).toLocalDate().minusDays(1).toString());
        return m;
    }
}
