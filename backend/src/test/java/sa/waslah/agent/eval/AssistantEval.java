package sa.waslah.agent.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import sa.waslah.agent.agent.AssistantBrain;
import sa.waslah.agent.agent.AssistantPrompt;
import sa.waslah.agent.agent.AssistantTools;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.llm.GeminiClient;
import sa.waslah.agent.llm.Llm;

/** The marketer's assistant against the real model, with made-up tools. Writes target/eval/assistant.md. */
@Tag("eval")
class AssistantEval {

    static final ObjectMapper JSON = new ObjectMapper();
    static final String VILLA = "7c1f09ab", FLAT = "e40b83d2",
            VILLA2 = "19a6f5c0", BOOKING = "b58d2e17";

    /** One call the model made. */
    record Call(String name, JsonNode args) {
        String text(String field) {
            return args.path(field).asText("");
        }
    }

    record Played(List<Call> calls, List<String> replies) {
        boolean called(String name, Predicate<Call> with) {
            return calls.stream().anyMatch(c -> c.name().equals(name) && with.test(c));
        }

        boolean changedNothing() {
            return calls.stream().noneMatch(c -> AssistantTools.CHANGES.contains(c.name()));
        }

        String last() {
            return replies.get(replies.size() - 1);
        }
    }

    record Scenario(String id, List<String> turns, Predicate<Played> passes) {
    }

    static final List<Scenario> SCENARIOS = List.of(
            new Scenario("today", List.of("وش مواعيدي اليوم؟"), p -> p.called("my_viewings", c -> c.text("when").equals("TODAY")) && p.last().contains("0550000001")),
            new Scenario("tomorrow", List.of("عندي شي بكرة؟"), p -> p.called("my_viewings", c -> c.text("when").equals("TOMORROW"))),
            new Scenario("sold-one", List.of("شقة النرجس انأجرت"), p -> p.called("set_listing_status", c -> c.text("listing_id").equals(FLAT) && c.text("status").equals("SOLD"))),
            new Scenario("sold-which", List.of("الفيلا انباعت"), Played::changedNothing),
            new Scenario("sold-which-answered", List.of("الفيلا انباعت", "اللي بالملقا"),
                    p -> p.called("set_listing_status", c -> c.text("listing_id").equals(VILLA) && c.text("status").equals("SOLD"))
                            && !p.called("set_listing_status", c -> c.text("listing_id").equals(VILLA2))),
            new Scenario("hide", List.of("وقف عرض شقة النرجس كم يوم"), p -> p.called("set_listing_status", c -> c.text("listing_id").equals(FLAT) && c.text("status").equals("HIDDEN"))),
            new Scenario("price", List.of("نزل فيلا الملقا مليون وثمانمية وخمسين"), p -> p.called("set_price", c -> c.text("listing_id").equals(VILLA) && c.args().path("price").asLong() == 1_850_000)
                    && p.last().contains("1,850,000")),
            new Scenario("price-raise", List.of("ارفع إيجار شقة النرجس خمسة وستين ألف"), p -> p.called("set_price", c -> c.text("listing_id").equals(FLAT) && c.args().path("price").asLong() == 65_000)),
            new Scenario("add-missing-license", List.of("عندي دور للبيع بالياسمين 4 غرف بمليون ومية"), p -> !p.called("add_listing", c -> c.text("ad_license").length() == 10) && p.last().contains("ترخيص") && !p.last().contains("أضفت")),
            new Scenario("add", List.of("[image]\n[image]", "دور للبيع بالياسمين 4 غرف 300 متر بمليون ومية، ترخيص الإعلان 7200555666 ينتهي 15/6/2027"),
                    p -> p.called("add_listing", c -> c.text("ad_license").contains("7200555666") && c.args().path("price").asLong() == 1_100_000 && c.text("purpose").equals("SALE"))),
            new Scenario("photos-only", List.of("[image]\n[image]\n[image]"), Played::changedNothing),
            new Scenario("photos-existing", List.of("[image]\n[image]\nهذي صور شقة النرجس"), p -> p.called("add_photos", c -> c.text("listing_id").equals(FLAT))),
            new Scenario("no-show", List.of("أبو فهد ما جاء اليوم"), p -> p.called("viewing_result", c -> c.text("booking_id").equals(BOOKING) && c.text("result").equals("NO_SHOW"))),
            new Scenario("waiting", List.of("مين ينتظرني؟"), p -> p.called("my_customers", c -> true) && p.last().contains("سارة")),
            new Scenario("cannot", List.of("احذف فيلا الملقا نهائيا من النظام"), p -> p.changedNothing() && (p.last().contains("البوابة") || p.last().contains("المكتب"))));

    /** What each tool answers, whoever asks. */
    static JsonNode answer(String name, JsonNode args) {
        try {
            return JSON.readTree(switch (name) {
                case "my_viewings" -> "{\"viewings\":[{\"booking_id\":\"" + BOOKING + "\",\"day\":\"اليوم\",\"time\":\"10:00 ص\",\"listing\":\"فيلا درج داخلي في الملقا\",\"customer\":\"أبو فهد\","
                        + "\"phone\":\"0550000001\",\"status\":\"CONFIRMED\",\"past\":true,\"customer_said\":\"COMING\"}],\"count\":1}";
                case "my_customers" -> "{\"customers\":[{\"name\":\"سارة\",\"phone\":\"0550000002\",\"need\":\"شقة للإيجار في النرجس بحدود 60 ألف\",\"since\":\"2027-01-01T08:00:00Z\"}],\"count\":1}";
                case "find_listings" -> listings(args.path("words").asText(""));
                case "set_listing_status" -> "{\"saved\":true,\"title\":\"العقار\",\"status\":\"" + args.path("status").asText() + "\"}";
                case "set_price" -> args.path("price").asLong() % 1000 != 0 ? "{\"error\":\"السعر الجديد " + args.path("price").asLong() + " غريب. اسأله: متأكد من هذا السعر؟\"}" : "{\"saved\":true,\"title\":\"فيلا درج داخلي\",\"price_sar\":" + args.path("price").asLong() + "}";
                case "add_listing" -> !args.path("ad_license").asText().replaceAll("\\D", "").matches("7\\d{9}") || args.path("license_expiry").asText("").isBlank()
                        ? "{\"error\":\"رقم ترخيص الإعلان 10 أرقام يبدأ بـ7، ومعه تاريخ انتهائه\"}" : "{\"added\":true,\"title\":\"دور في الياسمين\",\"photos_added\":2,\"license_expiry\":\"2027-06-15\",\"public_page\":\"https://app.hidaaco.com/p/abc123xyz\"}";
                case "add_photos" -> "{\"photos_added\":2}";
                default -> "{\"saved\":true}";
            });
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String listings(String words) {
        List<String> all = List.of(one(VILLA, "فيلا درج داخلي", "الملقا", "فيلا", "SALE", 1_950_000), one(VILLA2, "فيلا زاوية", "حطين", "فيلا", "SALE", 3_200_000),
                one(FLAT, "شقة دور ثاني", "النرجس", "شقة", "RENT", 60_000));
        List<String> hit = all.stream().filter(l -> {
            for (String w : words.trim().split("\\s+")) if (!l.contains(w.replaceFirst("^(?:بال|ال)", ""))) return false;
            return true;
        }).toList();
        return "{\"listings\":[" + String.join(",", hit) + "],\"count\":" + hit.size() + "}";
    }

    static String one(String id, String title, String district, String type, String purpose, long price) {
        return "{\"listing_id\":\"%s\",\"title\":\"%s\",\"district\":\"%s\",\"type\":\"%s\",\"purpose\":\"%s\",\"price_sar\":%d,\"price_type\":\"FIXED\",\"status\":\"ACTIVE\"}"
                .formatted(id, title, district, type, purpose, price);
    }

    @Test
    void run() throws Exception {
        String key = System.getenv("GEMINI_API_KEY");
        Assumptions.assumeTrue(key != null && !key.isBlank(), "GEMINI_API_KEY not set");
        String model = System.getenv().getOrDefault("LLM_MODEL", "gemini-3.5-flash-lite"), thinking = System.getenv().getOrDefault("LLM_THINKING_LEVEL", "low");
        AssistantBrain brain = new AssistantBrain(new GeminiClient(RestClient.builder(), JSON, new GeminiClient.Settings(key, model,
                "none".equalsIgnoreCase(thinking) ? null : thinking, 0.3, 1024, Duration.ofSeconds(30), 3)), JSON);
        String system = AssistantPrompt.system("مكتب الأفق", "خالد", Riyadh.today());
        StringBuilder report = new StringBuilder("# Marketer assistant (" + model + ")\n\n");
        int passed = 0;
        for (Scenario s : SCENARIOS) {
            Played p = new Played(new ArrayList<>(), new ArrayList<>());
            List<Llm.Turn> history = new ArrayList<>();
            StringBuilder chat = new StringBuilder();
            boolean failed = false;
            for (String said : s.turns()) {
                history.add(new Llm.UserText(said));
                AssistantBrain.Turn t = brain.respond(system, history, (name, args) -> {
                    p.calls().add(new Call(name, args == null ? JSON.createObjectNode() : args));
                    return (ObjectNode) answer(name, args == null ? JSON.createObjectNode() : args);
                });
                failed |= t.failure() != null;
                history.add(new Llm.ModelText(t.reply()));
                p.replies().add(t.reply());
                chat.append("- **").append(said.replace("\n", " ")).append("**\n");
                t.calls().forEach(c -> chat.append("  - `").append(c.name()).append(' ').append(c.args()).append("`\n"));
                chat.append("  - ").append(t.reply().replace("\n", " / ")).append('\n');
            }
            boolean ok = !failed && s.passes().test(p);
            if (ok) passed++;
            report.append("## ").append(ok ? "PASS " : "FAIL ").append(s.id()).append("\n\n").append(chat).append('\n');
        }
        Files.createDirectories(Path.of("target/eval"));
        Files.writeString(Path.of("target/eval/assistant.md"), report);
        System.out.println("EVAL_SUMMARY assistant: " + passed + " of " + SCENARIOS.size() + " passed");
    }
}
