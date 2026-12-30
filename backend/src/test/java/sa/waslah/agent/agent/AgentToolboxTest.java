package sa.waslah.agent.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.llm.Llm;

/** What the model is told it can do is what it can do. */
class AgentToolboxTest extends IntegrationTest {

    @Autowired List<AgentTool> tools;
    @Autowired List<BeforeTheAgent> before;
    @Autowired List<AssistantTool> assistantTools;
    @Autowired ObjectMapper json;

    @Test
    void everyToolTheModelKnowsHasAClass() {
        assertThat(tools).extracting(AgentTool::name)
                .containsExactlyInAnyOrderElementsOf(AgentTools.specs(json).stream().map(Llm.Tool::name).toList());
        assertThat(assistantTools).extracting(AssistantTool::name)
                .containsExactlyInAnyOrderElementsOf(AssistantTools.specs(json).stream().map(Llm.Tool::name).toList());
    }

    @Test
    void limitsComeFirst() {
        assertThat(before.stream().map(b -> b.getClass().getSimpleName()).toList())
                .containsExactly("MarketerAssistant", "ReplyLimits", "OwnerReplies", "RenewalReplies", "RatingReplies", "ViewingReplies", "WhyNotReplies", "NoShowReplies", "OpenHouseReplies");
    }
}
