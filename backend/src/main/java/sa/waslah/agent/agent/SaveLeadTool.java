package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.listing.PropertyTypes;

/** Writes down what the customer wants, a little at a time: what is not said keeps its last value. */
@Component
class SaveLeadTool implements AgentTool {

    private final JdbcClient jdbc;
    private final Leads leads;

    SaveLeadTool(JdbcClient jdbc, Leads leads) {
        this.jdbc = jdbc;
        this.leads = leads;
    }

    @Override
    public String name() {
        return AgentTools.SAVE_LEAD;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        jdbc.sql("""
                insert into leads (conversation_id, office_id, customer_name, purpose, property_type, districts,
                                   budget_min, budget_max, payment, timeline, notes)
                values (:c, :o, :name, :purpose, :ptype, :districts, :bmin, :bmax, :payment, :timeline, :notes)
                on conflict (conversation_id) do update set
                    customer_name = coalesce(excluded.customer_name, leads.customer_name),
                    purpose       = coalesce(excluded.purpose, leads.purpose),
                    property_type = coalesce(excluded.property_type, leads.property_type),
                    districts     = coalesce(excluded.districts, leads.districts),
                    budget_min    = coalesce(excluded.budget_min, leads.budget_min),
                    budget_max    = coalesce(excluded.budget_max, leads.budget_max),
                    payment       = coalesce(excluded.payment, leads.payment),
                    timeline      = coalesce(excluded.timeline, leads.timeline),
                    notes         = coalesce(excluded.notes, leads.notes),
                    updated_at    = now()""")
                .param("c", run.conversation).param("o", run.office)
                .param("name", a.text("customer_name")).param("purpose", a.text("purpose"))
                .param("ptype", PropertyTypes.canonical(a.text("property_type"))).param("districts", a.text("districts"))
                .param("bmin", a.number("budget_min")).param("bmax", a.number("budget_max"))
                .param("payment", a.text("payment")).param("timeline", a.text("timeline"))
                .param("notes", a.text("notes"))
                .update();
        ObjectNode out = AgentTool.result().put("saved", true);
        ArrayNode missing = out.putArray("still_unknown");
        leads.of(run.conversation).unknown().forEach(missing::add);
        return out;
    }
}
