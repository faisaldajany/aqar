package sa.waslah.agent.affiliate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.admin.OpsAudit;

/** The team's console for marketers: add them, set their rate, see their clients and earnings, record payouts. */
@RestController
public class OpsAffiliatesController {

    private final OpsAudit audit;
    private final Affiliates affiliates;
    private final AffiliatePage pages;
    private final AffiliateInvites invites;

    public OpsAffiliatesController(OpsAudit audit, Affiliates affiliates, AffiliatePage pages, AffiliateInvites invites) {
        this.audit = audit;
        this.affiliates = affiliates;
        this.pages = pages;
        this.invites = invites;
    }

    record Payout(String reference, String note) {
    }

    @GetMapping("/api/ops/affiliates")
    List<Map<String, Object>> list() {
        return affiliates.list();
    }

    @GetMapping("/api/ops/affiliates/options")
    List<Map<String, Object>> options() {
        return affiliates.options();
    }

    /** Adds a marketer and sends the invitation. */
    @PostMapping("/api/ops/affiliates")
    Map<String, Object> create(@RequestBody Affiliates.NewAffiliate n) {
        UUID id = affiliates.create(n);
        AffiliateInvites.Invite invite = invites.invite(id);
        audit.record("AFFILIATE_CREATED", null, id.toString(), n.fullName() + " · " + n.commissionPercent().stripTrailingZeros().toPlainString() + "%");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("inviteUrl", invite.url());
        m.put("emailed", invite.emailed());
        return m;
    }

    @GetMapping("/api/ops/affiliates/{id}")
    Map<String, Object> page(@PathVariable UUID id) {
        return pages.of(id, true);
    }

    @PatchMapping("/api/ops/affiliates/{id}")
    Map<String, Object> update(@PathVariable UUID id, @RequestBody Affiliates.Changes c) {
        affiliates.update(id, c);
        StringBuilder what = new StringBuilder();
        if (c != null && c.commissionPercent() != null) what.append("rate ").append(c.commissionPercent().stripTrailingZeros().toPlainString()).append("% ");
        if (c != null && c.active() != null) what.append(c.active() ? "on " : "off ");
        audit.record("AFFILIATE_UPDATED", null, id.toString(), what.toString().trim());
        return pages.of(id, true);
    }

    @PostMapping("/api/ops/affiliates/{id}/invite")
    AffiliateInvites.Invite invite(@PathVariable UUID id) {
        AffiliateInvites.Invite i = invites.invite(id);
        audit.record("AFFILIATE_INVITE", null, id.toString(), i.emailed() ? "emailed" : "shown");
        return i;
    }

    @PostMapping("/api/ops/affiliates/{id}/payouts")
    Map<String, Object> payout(@PathVariable UUID id, @RequestBody(required = false) Payout p) {
        Map<String, Object> out = affiliates.payout(id, p == null ? null : p.reference(), p == null ? null : p.note());
        audit.record("AFFILIATE_PAYOUT", null, id.toString(), out.get("amountHalalas") + " halalas" + (p != null && p.reference() != null ? " · " + p.reference() : ""));
        return out;
    }

}
