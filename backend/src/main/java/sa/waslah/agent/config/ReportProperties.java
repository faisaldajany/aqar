package sa.waslah.agent.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("waslah.report")
public record ReportProperties(String template, String templateLanguage) {
}
