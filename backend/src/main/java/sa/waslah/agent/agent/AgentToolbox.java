package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.listing.Installments;
import sa.waslah.agent.listing.Shortlists;
import sa.waslah.agent.rental.Maintenance;

/** The agent's tools, opened for one chat at a time. They run as the office, so they see only its data. */
@Component
class AgentToolbox {

    private static final Logger log = LoggerFactory.getLogger(AgentToolbox.class);

    private final JdbcClient jdbc;
    private final Map<String, AgentTool> tools;
    private final Installments installments;
    private final Shortlists shortlists;
    private final Maintenance maintenance;

    AgentToolbox(JdbcClient jdbc, List<AgentTool> tools, Installments installments, Shortlists shortlists, Maintenance maintenance) {
        this.shortlists = shortlists;
        this.maintenance = maintenance;
        this.installments = installments;
        this.jdbc = jdbc;
        this.tools = tools.stream().collect(Collectors.toMap(AgentTool::name, Function.identity()));
    }

    Tools open(Incoming in) {
        String customer = jdbc.sql("""
                        select coalesce(k.profile_name, '') || ' (' || k.wa_id || ')'
                        from conversations c join contacts k on k.id = c.contact_id where c.id = ?""")
                .param(in.conversation()).query(String.class).single();
        Set<String> off = new HashSet<>();
        if (installments.terms().isEmpty()) off.add(AgentTools.INSTALLMENT);
        if (!shortlists.used()) off.add(AgentTools.SHORTLIST);
        if (maintenance.homes(in.chat.waId()).isEmpty()) off.add(AgentTools.MAINTENANCE);
        return new Tools(new ToolRun(in, customer, off));
    }

    final class Tools implements AgentTools {

        private final ToolRun run;
        private final List<String> errors = new ArrayList<>();

        private Tools(ToolRun run) {
            this.run = run;
        }

        @Override
        public JsonNode call(String name, JsonNode args) {
            AgentTool tool = tools.get(name);
            if (tool == null) return AgentTool.error("unknown tool " + name);
            try {
                return tool.run(new ToolArgs(args), run);
            } catch (RuntimeException e) {
                log.warn("Tool {} failed", name, e);
                Throwable root = e;
                while (root.getCause() != null) root = root.getCause();
                String detail = name + ": " + root.getClass().getSimpleName() + " " + root.getMessage();
                errors.add(detail.length() > 300 ? detail.substring(0, 300) : detail);
                return AgentTool.error("tool failed");
            }
        }

        @Override
        public Set<String> off() {
            return run.off;
        }

        @Override
        public List<String> licensesSeen() {
            return run.licenses();
        }

        @Override
        public boolean handedOff() {
            return run.handedOff();
        }

        /** Internal errors from this run, for the run log only (never shown to the model or customer). */
        List<String> errors() {
            return List.copyOf(errors);
        }
    }
}
