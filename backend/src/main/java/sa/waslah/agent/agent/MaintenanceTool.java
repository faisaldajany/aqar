package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;
import sa.waslah.agent.rental.Maintenance;

/** A tenant says something at home is broken. */
@Component
class MaintenanceTool implements AgentTool {

    private final Maintenance maintenance;

    MaintenanceTool(Maintenance maintenance) {
        this.maintenance = maintenance;
    }

    @Override
    public String name() {
        return AgentTools.MAINTENANCE;
    }

    @Override
    public JsonNode run(ToolArgs a, ToolRun run) {
        String details = a.text("details");
        if (details == null) return AgentTool.error("details is what is broken and where");
        if (maintenance.homes(run.chat.waId()).isEmpty()) return AgentTool.error("not a tenant of this office. Call handoff_to_marketer");
        maintenance.report(run.chat.waId(), run.conversation, details, a.yes("urgent"), a.text("home"));
        return AgentTool.result().put("recorded", true).put("note", "قل له إن البلاغ وصل المكتب وبيوصله التحديث هنا. لا تعده بموعد ولا تقل من يتحمل التكلفة. وإذا عنده صورة فليرسلها.");
    }
}
