package sa.waslah.agent.rental;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.text.Words;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * بلاغات الصيانة: what a tenant of the office says is broken, on WhatsApp, until it is fixed. The tenant hears each step; the owner
 * hears when the office decides to tell them, because some of it is theirs to pay for.
 */
@Service
public class Maintenance {

    enum Status {
        OPEN("وصل البلاغ للمكتب"), WORKING("بدأنا فيه، والفني يتواصل معك"), DONE("خلص. إذا بقى شي قل لنا");

        final String toTenant;

        Status(String toTenant) {
            this.toTenant = toTenant;
        }
    }

    record Change(Status status) {
    }

    private record Report(UUID conversation, String details, String title, String tenant, String owner, String ownerPhone) {
    }

    private final JdbcClient jdbc;
    private final WhatsAppSender sender;
    private final OfficeAlerts alerts;
    private final PlanLimits plans;

    Maintenance(JdbcClient jdbc, WhatsAppSender sender, OfficeAlerts alerts, PlanLimits plans) {
        this.jdbc = jdbc;
        this.sender = sender;
        this.alerts = alerts;
        this.plans = plans;
    }

    /** The homes this phone rents through the office; none when it is not a tenant's, or the plan has not this. */
    public List<String> homes(String waId) {
        List<String> homes = jdbc.sql("select title from rentals where tenant_phone = ? and ended_at is null order by created_at desc limit 5").param(waId).query(String.class).list();
        return homes.isEmpty() || !plans.has(PlanLimits.Feature.MAINTENANCE) ? List.of() : homes;
    }

    /**
     * Writes it down. More about the same thing within a day is added to it.
     *
     * @param home which one, for a tenant of several; the latest when it is not clear
     */
    public void report(String waId, UUID conversation, String details, boolean urgent, String home) {
        record Home(UUID id, String title, String tenant) {
        }
        List<Home> homes = jdbc.sql("select id, title, tenant_name from rentals where tenant_phone = ? and ended_at is null order by created_at desc").param(waId)
                .query((rs, n) -> new Home(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).list();
        Home h = homes.stream().filter(x -> home != null && (x.title().contains(home) || home.contains(x.title()))).findFirst().orElse(homes.get(0));
        String what = Words.oneLine(details.length() > 1000 ? details.substring(0, 1000) : details);
        UUID same = jdbc.sql("""
                        update maintenance set details = left(details || E'\\n' || ?, 2000), urgent = urgent or ?, updated_at = now()
                        where id = (select id from maintenance where rental_id = ? and conversation_id = ? and status = 'OPEN' and created_at > now() - interval '1 day' order by created_at desc limit 1)
                        returning id""").params(what, urgent, h.id(), conversation).query(UUID.class).optional().orElse(null);
        if (same != null && !urgent) return;
        UUID id = same != null ? same : jdbc.sql("insert into maintenance (office_id, rental_id, conversation_id, details, urgent) values (?, ?, ?, ?, ?) returning id")
                .params(TenantContext.require(), h.id(), conversation, what, urgent).query(UUID.class).single();
        alerts.raise(TenantContext.require(), "MAINTENANCE", id, (urgent ? "بلاغ صيانة مستعجل" : "بلاغ صيانة") + " من " + h.tenant() + " في «" + h.title() + "»: " + what,
                "maintenance-" + id + (urgent ? "-urgent" : ""));
    }

    List<Map<String, Object>> list() {
        return jdbc.sql("""
                        select m.id, m.conversation_id, r.title, r.tenant_name, m.details, m.urgent, m.status, m.owner_told_at is not null, r.owner_phone is not null, m.created_at
                        from maintenance m join rentals r on r.id = m.rental_id
                        where m.status <> 'DONE' or m.updated_at > now() - interval '30 days'
                        order by (m.status = 'DONE'), m.urgent desc, m.created_at desc limit 200""")
                .query((rs, n) -> {
                    Map<String, Object> x = new LinkedHashMap<>();
                    x.put("id", rs.getObject(1, UUID.class));
                    x.put("conversationId", rs.getObject(2, UUID.class));
                    x.put("title", rs.getString(3));
                    x.put("tenant", rs.getString(4));
                    x.put("details", rs.getString(5));
                    x.put("urgent", rs.getBoolean(6));
                    x.put("status", rs.getString(7));
                    x.put("ownerTold", rs.getBoolean(8));
                    x.put("hasOwner", rs.getBoolean(9));
                    x.put("at", rs.getTimestamp(10).toInstant().toString());
                    return x;
                }).list();
    }

    /** The next step, and the tenant hears of it. Returns whether they did. */
    boolean move(UUID id, Status to) {
        if (to == null) throw ApiException.badRequest("bad_status", "حدد حالة البلاغ");
        Report r = find(id);
        if (jdbc.sql("update maintenance set status = ?, updated_at = now() where id = ? and status <> ?").params(to.name(), id, to.name()).update() == 0) return true;
        List<String> params = List.of(r.tenant(), r.title(), to.toTenant);
        String text = WaTemplates.Kind.MAINTENANCE.fill(params);
        return sender.toCustomer(r.conversation(), new WhatsAppSender.Message(text, WaTemplates.Kind.MAINTENANCE, params, text)).ok();
    }

    /** Tells the owner what was reported, once. */
    void tellOwner(UUID id) {
        plans.require(PlanLimits.Feature.MAINTENANCE);
        Report r = find(id);
        if (r.ownerPhone() == null) throw ApiException.badRequest("no_owner", "أضف جوال المالك في العقد أولا");
        if (jdbc.sql("update maintenance set owner_told_at = now() where id = ? and owner_told_at is null").param(id).update() == 0) throw ApiException.conflict("told", "المالك عنده خبر من قبل");
        String what = Words.oneLine(r.details());
        WhatsAppSender.Sent s = sender.toPhone(r.ownerPhone(), WaTemplates.Kind.MAINTENANCE, List.of(r.owner(), r.title(), "وصل بلاغ: " + (what.length() > 300 ? what.substring(0, 300) : what)));
        if (s.ok()) return;
        jdbc.sql("update maintenance set owner_told_at = null where id = ?").param(id).update();
        throw ApiException.conflict("not_sent", s.error());
    }

    private Report find(UUID id) {
        return jdbc.sql("""
                        select m.conversation_id, m.details, r.title, r.tenant_name, coalesce(nullif(trim(r.owner_name), ''), 'مالكنا العزيز'), r.owner_phone
                        from maintenance m join rentals r on r.id = m.rental_id where m.id = ?""").param(id)
                .query((rs, n) -> new Report(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6))).optional()
                .orElseThrow(() -> ApiException.notFound("no_report", "البلاغ غير موجود"));
    }
}
