package sa.waslah.agent.customers;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * One message to a serious customer who stopped replying for as many days as the office chose: the approved template,
 * once per quiet spell. Runs as the office.
 */
@Service
public class CheckIns {

    private static final Logger log = LoggerFactory.getLogger(CheckIns.class);
    static final int PER_RUN = 30, MAX_REFUSED = 10;

    private final JdbcClient jdbc;
    private final WaitingCustomers customers;
    private final WhatsAppSender sender;

    CheckIns(JdbcClient jdbc, WaitingCustomers customers, WhatsAppSender sender) {
        this.jdbc = jdbc;
        this.customers = customers;
        this.sender = sender;
    }

    /** Returns how many were sent. */
    int sendDue() {
        Integer days = jdbc.sql("select quiet_followup_days from offices").query(Integer.class).optional().orElse(null);
        if (days == null) return 0;
        int sent = 0;
        List<UUID> refused = new ArrayList<>();
        for (Matching.Candidate c : customers.quietFor(days, PER_RUN * 3)) {
            if (sent >= PER_RUN) break;
            if (Temperature.of(c.purpose(), c.budgetMax(), c.payment(), c.timeline()) == Temperature.COLD) continue;
            WhatsAppSender.Sent r = sender.template(c.conversationId(), OutreachMessages.checkIn(c));
            if (r.problem() == WhatsAppSender.Problem.REFUSED && refused.size() < MAX_REFUSED) {
                refused.add(c.conversationId()); // this number, not everyone: the rest still get theirs
                continue;
            }
            if (!r.ok()) {
                // Usually the template is not approved yet: the same for everyone, so stop until the next run.
                log.info("Check-ins for office {} paused: {}", TenantContext.require(), r.error());
                break;
            }
            jdbc.sql("update conversations set checked_in_at = now() where id = ?").param(c.conversationId()).update();
            sent++;
        }
        // Others went out, so these numbers are the problem: not tried again until they write.
        if (sent > 0) for (UUID id : refused) jdbc.sql("update conversations set checked_in_at = now() where id = ?").param(id).update();
        return sent;
    }
}
