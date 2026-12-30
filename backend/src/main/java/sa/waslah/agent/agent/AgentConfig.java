package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.concurrent.ThreadPoolExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;
import sa.waslah.agent.common.BackgroundWork;
import sa.waslah.agent.config.WaslahProperties;
import sa.waslah.agent.llm.GeminiClient;
import sa.waslah.agent.llm.Llm;
import sa.waslah.agent.llm.ScriptedLlmClient;

@Configuration
@EnableAsync
public class AgentConfig {

    private static final Logger log = LoggerFactory.getLogger(AgentConfig.class);

    @Bean
    Llm.Client llmClient(WaslahProperties props, RestClient.Builder builder, ObjectMapper json) {
        WaslahProperties.Llm c = props.llm();
        if (c.useGemini()) {
            log.info("Agent model: {} (thinking={})", c.model(), c.thinkingLevel());
            return new GeminiClient(builder, json, new GeminiClient.Settings(c.apiKey(), c.model(), c.thinkingLevel(),
                    c.temperature(), c.maxOutputTokens(), Duration.ofSeconds(c.timeoutSeconds()), 1));
        }
        log.warn("No model API key configured: the agent answers with a fixed development reply.");
        return new ScriptedLlmClient();
    }

    @Bean
    AgentBrain agentBrain(Llm.Client client, ObjectMapper json) {
        return new AgentBrain(client, json);
    }

    @Bean
    AssistantBrain assistantBrain(Llm.Client client, ObjectMapper json) {
        return new AssistantBrain(client, json);
    }

    @Bean(name = "agentExecutor")
    ThreadPoolTaskExecutor agentExecutor() {
        ThreadPoolTaskExecutor ex = new ThreadPoolTaskExecutor();
        // A reply mostly waits: for the customer to finish typing, then for the model. The queue only fills once all of these
        // are busy, and a pool grows past its core size only when the queue is full, so the core is the real number.
        ex.setCorePoolSize(32);
        ex.setMaxPoolSize(32);
        ex.setAllowCoreThreadTimeOut(true);
        ex.setQueueCapacity(2000);
        ex.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        // A new version is being deployed: Cloud Run gives ten seconds. What does not finish is picked up by MissedMessages.
        ex.setWaitForTasksToCompleteOnShutdown(true);
        ex.setAwaitTerminationSeconds(8);
        ex.setThreadNamePrefix("agent-");
        // Counted from the moment a reply is queued, so the instance keeps its CPU until it is sent.
        ex.setTaskDecorator(BackgroundWork::track);
        ex.initialize();
        return ex;
    }
}
