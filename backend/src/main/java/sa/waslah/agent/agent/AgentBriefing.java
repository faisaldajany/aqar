package sa.waslah.agent.agent;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.listing.Installments;

/** What the agent knows about the office it answers for. */
@Component
class AgentBriefing {

    record Office(String name, String fal, List<AgentPrompt.Fact> facts, boolean installments) {

        String system() {
            return AgentPrompt.system(name, fal, Riyadh.today(), facts) + (installments ? AgentPrompt.INSTALLMENTS : "");
        }

        String introduced(String reply, boolean first) {
            return AgentPrompt.withIntro(reply, first, name, fal);
        }
    }

    private final JdbcClient jdbc;
    private final Installments installments;

    AgentBriefing(JdbcClient jdbc, Installments installments) {
        this.installments = installments;
        this.jdbc = jdbc;
    }

    Office office() {
        List<AgentPrompt.Fact> facts = jdbc.sql("select question, answer from agent_facts order by created_at limit 40")
                .query((rs, n) -> new AgentPrompt.Fact(rs.getString(1), rs.getString(2))).list();
        boolean estimates = installments.terms().isPresent();
        return jdbc.sql("select name, fal_license from offices").query((rs, n) -> new Office(rs.getString(1), rs.getString(2), facts, estimates))
                .optional().orElse(new Office("المكتب", null, facts, estimates));
    }
}
