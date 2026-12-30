package sa.waslah.agent.agent;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.Riyadh;

/** What the agent knows about the office it answers for. */
@Component
class AgentBriefing {

    record Office(String name, String fal, List<AgentPrompt.Fact> facts) {

        String system() {
            return AgentPrompt.system(name, fal, Riyadh.today(), facts);
        }

        String introduced(String reply, boolean first) {
            return AgentPrompt.withIntro(reply, first, name, fal);
        }
    }

    private final JdbcClient jdbc;

    AgentBriefing(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Office office() {
        List<AgentPrompt.Fact> facts = jdbc.sql("select question, answer from agent_facts order by created_at limit 40")
                .query((rs, n) -> new AgentPrompt.Fact(rs.getString(1), rs.getString(2))).list();
        return jdbc.sql("select name, fal_license from offices").query((rs, n) -> new Office(rs.getString(1), rs.getString(2), facts))
                .optional().orElse(new Office("المكتب", null, facts));
    }
}
