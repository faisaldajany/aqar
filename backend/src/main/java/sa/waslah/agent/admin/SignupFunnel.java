package sa.waslah.agent.admin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.tenant.TenantContext;

/** How far the offices that signed up got. */
@Service
public class SignupFunnel {

    private final JdbcClient jdbc;
    private final OfficeBooks books;

    public SignupFunnel(JdbcClient jdbc, OfficeBooks books) {
        this.jdbc = jdbc;
        this.books = books;
    }

    /**
     * How far offices that signed up in the last {@code days} days (0 = all) got, in onboarding order: WhatsApp linked
     * (a real number, not the test one), listings added, a first customer conversation, a paid subscription. Each step
     * is counted on its own; "stuck" lists offices with the first step they have not done.
     */
    Map<String, Object> of(int days) {
        Instant since = days <= 0 ? Instant.EPOCH : Riyadh.today().minusDays(days - 1L).atStartOfDay(Riyadh.ZONE).toInstant();
        int signedUp = 0, whatsapp = 0, listings = 0, conversation = 0, paid = 0;
        List<Map<String, Object>> stuck = new ArrayList<>();
        for (OfficeOnBooks o : books.all()) {
            if (o.createdAt().isBefore(since) || o.internal()) continue;
            signedUp++;
            boolean[] s = TenantContext.call(o.id(), () -> new boolean[]{
                    exists("select 1 from wa_accounts where verified_name is distinct from 'مكتب تجريبي'"),
                    exists("select 1 from listings"),
                    exists("select 1 from conversations c join contacts k on k.id = c.contact_id where c.origin = 'CHAT' and k.wa_id <> '"
                            + ConversationStore.SANDBOX + "'"),
                    exists("select 1 from invoices where kind = 'SUBSCRIPTION' and status = 'PAID'")});
            if (s[0]) whatsapp++;
            if (s[1]) listings++;
            if (s[2]) conversation++;
            if (s[3]) paid++;
            String next = !s[0] ? "WHATSAPP" : !s[1] ? "LISTINGS" : !s[2] ? "CONVERSATION" : !s[3] ? "PAID" : null;
            if (next != null) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("officeId", o.id());
                m.put("office", o.name());
                m.put("createdAt", o.createdAt().toString());
                m.put("status", o.status());
                m.put("next", next);
                stuck.add(m);
            }
        }
        List<Map<String, Object>> steps = List.of(
                step("SIGNED_UP", signedUp), step("WHATSAPP", whatsapp), step("LISTINGS", listings),
                step("CONVERSATION", conversation), step("PAID", paid));
        stuck.sort(Comparator.comparing((Map<String, Object> m) -> (String) m.get("createdAt")).reversed());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("days", days);
        out.put("steps", steps);
        out.put("stuck", stuck.size() > 100 ? stuck.subList(0, 100) : stuck);
        return out;
    }

    private static Map<String, Object> step(String key, int count) {
        return Map.of("key", key, "count", count);
    }

    private boolean exists(String sql) {
        return jdbc.sql("select exists(" + sql + ")").query(Boolean.class).single();
    }
}
