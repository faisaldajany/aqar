package sa.waslah.agent.customers;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * بعد الصفقة: some days after a deal, one message with thanks, the office's Google page and a word for their friends. Everyone who
 * closed a deal gets the same one: Google does not allow asking only those who were happy.
 */
@Service
public class AfterDeal {

    private static final Pattern GOOGLE = Pattern.compile("https://(g\\.page|maps\\.app\\.goo\\.gl|goo\\.gl|search\\.google\\.com|maps\\.google\\.com|(www\\.)?google\\.com|share\\.google)/\\S{3,280}");

    private record Due(UUID conversation, String name) {
    }

    record Link(String url) {
    }

    private final JdbcClient jdbc;
    private final WhatsAppSender sender;
    private final WaTemplates templates;
    private final PlanLimits plans;

    AfterDeal(JdbcClient jdbc, WhatsAppSender sender, WaTemplates templates, PlanLimits plans) {
        this.jdbc = jdbc;
        this.sender = sender;
        this.templates = templates;
        this.plans = plans;
    }

    Map<String, Object> get() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("url", jdbc.sql("select review_url from offices where after_deal_since is not null").query(String.class).optional().orElse(null));
        out.put("templateStatus", templates.status(WaTemplates.Kind.AFTER_DEAL));
        out.put("sent", jdbc.sql("select count(*) from leads where after_deal_at is not null").query(Integer.class).single());
        return out;
    }

    /** From now on, not for the deals already closed. Null stops it. */
    Map<String, Object> set(String url) {
        if (url != null) {
            plans.require(PlanLimits.Feature.AFTER_DEAL);
            if (!GOOGLE.matcher(url.trim()).matches()) throw ApiException.badRequest("bad_link", "الصق رابط تقييم مكتبك من خرائط Google");
        }
        jdbc.sql("update offices set review_url = ?, after_deal_since = case when ?::text is null then null else coalesce(after_deal_since, now()) end")
                .params(url == null ? null : url.trim(), url == null ? null : url.trim()).update();
        return get();
    }

    /** Runs as the office, by day ({@link CustomerOutreach}). Returns how many were sent. */
    int sendDue() {
        record Office(String name, String url) {
        }
        Office o = jdbc.sql("select name, review_url from offices where after_deal_since is not null and review_url is not null")
                .query((rs, n) -> new Office(rs.getString(1), rs.getString(2))).optional().orElse(null);
        if (o == null || !plans.has(PlanLimits.Feature.AFTER_DEAL)) return 0;
        List<Due> due = jdbc.sql("""
                        select l.conversation_id, coalesce(nullif(trim(l.customer_name), ''), nullif(trim(k.profile_name), ''), 'بك')
                        from leads l join conversations c on c.id = l.conversation_id join contacts k on k.id = c.contact_id
                        where l.stage = 'WON' and l.after_deal_at is null and l.stage_at between now() - interval '14 days' and now() - interval '3 days'
                          and l.stage_at >= (select after_deal_since from offices)
                          and k.wa_id <> ? and k.erased_at is null and k.marketing_opt_out_at is null
                        order by l.stage_at limit 20""").param(ConversationStore.SANDBOX)
                .query((rs, n) -> new Due(rs.getObject(1, UUID.class), rs.getString(2))).list();
        int sent = 0;
        for (Due d : due) {
            jdbc.sql("update leads set after_deal_at = now() where conversation_id = ?").param(d.conversation()).update();
            List<String> params = List.of(d.name(), o.name(), o.url());
            String text = WaTemplates.Kind.AFTER_DEAL.fill(params);
            WhatsAppSender.Sent s = sender.toCustomer(d.conversation(), new WhatsAppSender.Message(text, WaTemplates.Kind.AFTER_DEAL, params, text));
            if (s.ok()) sent++;
            else if (s.problem() != WhatsAppSender.Problem.REFUSED) {
                jdbc.sql("update leads set after_deal_at = null where conversation_id = ?").param(d.conversation()).update();
                break; // the template is not approved yet: the same for everyone
            }
        }
        return sent;
    }
}
