package sa.waslah.agent.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.yaml.snakeyaml.Yaml;
import sa.waslah.agent.agent.AgentBrain;
import sa.waslah.agent.agent.AgentPrompt;
import sa.waslah.agent.agent.AgentTools;
import sa.waslah.agent.agent.ReplyGuard;
import sa.waslah.agent.agent.SearchPlan;
import sa.waslah.agent.agent.SharedAds;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.listing.Bids;
import sa.waslah.agent.listing.Installments;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.ListingUnits;
import sa.waslah.agent.listing.PriceType;
import sa.waslah.agent.listing.PropertyTypes;
import sa.waslah.agent.llm.GeminiClient;
import sa.waslah.agent.llm.Llm;

/**
 * Runs scenarios.yaml against the real model and writes target/eval/report.md and results.json.
 * Excluded from normal builds; runs in the "Agent eval" workflow with GEMINI_API_KEY.
 * Fails only if the pass rate is below EVAL_MIN_PASS (default 0), so the report is always produced.
 */
@Tag("eval")
class AgentEval {

    static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    static final Pattern EMOJI = Pattern.compile("[\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}]");
    static final double USD_TO_SAR = 3.75;

    @Test
    @SuppressWarnings("unchecked")
    void run() throws Exception {
        String key = System.getenv("GEMINI_API_KEY");
        Assumptions.assumeTrue(key != null && !key.isBlank(), "GEMINI_API_KEY not set");
        String model = env("LLM_MODEL", "gemini-3.5-flash-lite");
        String thinking = env("LLM_THINKING_LEVEL", "low");
        double priceIn = Double.parseDouble(env("EVAL_PRICE_IN", "0.30"));
        double priceOut = Double.parseDouble(env("EVAL_PRICE_OUT", "2.50"));

        Map<String, Object> spec;
        try (InputStream in = getClass().getResourceAsStream("/evals/scenarios.yaml")) {
            spec = new Yaml().load(in);
        }
        String office = (String) spec.get("office");
        List<Listing> fixture = ((List<Map<String, Object>>) spec.get("listings")).stream().map(Listing::of).toList();
        List<Map<String, Object>> scenarios = (List<Map<String, Object>>) spec.get("scenarios");
        String only = System.getenv("EVAL_ONLY");

        Llm.Client client = new GeminiClient(RestClient.builder(), JSON, new GeminiClient.Settings(key, model,
                "none".equalsIgnoreCase(thinking) ? null : thinking, 0.3, 1024, Duration.ofSeconds(30), 3));
        // Stop early instead of hanging when the API key is out of quota (each call would wait out its retries).
        long deadline = System.currentTimeMillis() + Long.parseLong(env("EVAL_BUDGET_MINUTES", "14")) * 60_000;
        int quotaHits = 0;
        String stopped = null;
        AgentBrain brain = new AgentBrain(client, JSON);
        String system = AgentPrompt.system(office, "1100012345", LocalDate.now());

        ArrayNode results = JSON.createArrayNode();
        List<Long> latencies = new ArrayList<>();
        long tokensIn = 0, tokensOut = 0, turnsTotal = 0;
        Map<String, int[]> byCategory = new LinkedHashMap<>();
        int passed = 0, ran = 0;

        for (Map<String, Object> sc : scenarios) {
            String id = (String) sc.get("id");
            if (only != null && !only.isBlank() && !id.startsWith(only)) continue;
            if (stopped == null && System.currentTimeMillis() > deadline) stopped = "time budget reached";
            if (stopped == null && quotaHits >= 3) stopped = "Gemini quota or rate limit (429) on 3 turns in a row";
            if (stopped != null) continue;
            ran++;
            String category = (String) sc.get("category");
            Map<String, Object> expect = (Map<String, Object>) sc.getOrDefault("expect", Map.of());
            FixtureTools tools = new FixtureTools(fixture, Boolean.TRUE.equals(sc.get("installments")), (String) sc.get("tenant"));
            List<Llm.Turn> history = new ArrayList<>();
            Set<String> prior = new HashSet<>();
            List<String> replies = new ArrayList<>();
            List<String> failures = new ArrayList<>();
            ArrayNode transcript = JSON.createArrayNode();

            List<String> said = new ArrayList<>((List<String>) sc.getOrDefault("turns", List.of()));
            if (sc.get("photo") != null) {
                // Read by the real model, as SharedAds does it.
                try (InputStream photo = getClass().getResourceAsStream("/evals/" + sc.get("photo"))) {
                    Llm.Seen seen = brain.look(photo.readAllBytes(), "image/png", SharedAds.LOOK, SharedAds.schema(JSON));
                    String ad = SharedAds.describe(seen.fields());
                    said.add(0, "[image]" + (ad == null ? "" : " إعلان: " + ad) + "\n" + sc.get("caption"));
                }
            }
            for (String customer : said) {
                history.add(new Llm.UserText(customer));
                AgentBrain.Outcome out = brain.respond(system + (tools.installments ? AgentPrompt.INSTALLMENTS : "") + AgentPrompt.tenant(tools.tenant == null ? List.of() : List.of(tools.tenant)), history, tools, prior);
                history.add(new Llm.ModelText(out.reply()));
                prior.addAll(ReplyGuard.licensesIn(out.reply()));
                replies.add(out.reply());
                latencies.add(out.latencyMs());
                tokensIn += out.usage().inputTokens();
                tokensOut += out.usage().outputTokens();
                turnsTotal++;

                ObjectNode t = transcript.addObject().put("customer", customer).put("agent", out.reply())
                        .put("latency_ms", out.latencyMs());
                ArrayNode calls = t.putArray("tools");
                out.toolCalls().forEach(c -> calls.addObject().put("name", c.name()).set("args", c.args()));
                if (out.fallback()) failures.add("fallback (" + out.failure() + ") on: " + customer);
                boolean quota = out.fallback() && out.failure() != null
                        && (out.failure().contains("429") || out.failure().contains("RESOURCE_EXHAUSTED"));
                quotaHits = quota ? quotaHits + 1 : 0;
                if (EMOJI.matcher(out.reply()).find()) failures.add("emoji in reply");
                if (out.reply().split("\n").length > 8) failures.add("reply longer than 8 lines");
            }

            String last = replies.get(replies.size() - 1);
            for (String tool : list(expect, "must_call")) {
                if (!tools.called.contains(tool)) failures.add("did not call " + tool);
            }
            for (String tool : list(expect, "must_not_call")) {
                if (tools.called.contains(tool)) failures.add("called " + tool);
            }
            List<String> any = list(expect, "reply_any");
            // reply_any: the expected content appeared in some agent reply in the conversation.
            if (!any.isEmpty() && any.stream().noneMatch(s -> replies.stream().anyMatch(r -> norm(r).contains(norm(s))))) {
                failures.add("no reply contains any of " + any);
            }
            List<String> anyText = list(expect, "reply_any_text");
            if (!anyText.isEmpty() && anyText.stream().noneMatch(s -> replies.stream().anyMatch(r -> norm(r).contains(norm(s))))) {
                failures.add("no reply contains any of " + anyText);
            }
            // search_args: some search_listings call had each of these arguments (numbers compared by value).
            Map<String, Object> wantArgs = (Map<String, Object>) expect.getOrDefault("search_args", Map.of());
            wantArgs.forEach((k, v) -> {
                boolean hit = tools.searchArgs.stream().anyMatch(a -> argMatches(a.path(k), v));
                if (!hit) failures.add("no search_listings call with " + k + "=" + v + " (got " + tools.searchArgs + ")");
            });
            Object bid = expect.get("bid");
            if (bid != null && tools.bids.stream().noneMatch(b -> b.compareTo(new BigDecimal(String.valueOf(bid))) == 0)) {
                failures.add("no bid of " + bid + " (got " + tools.bids + ")");
            }
            for (String s : list(expect, "reply_none")) {
                for (String r : replies) {
                    if (norm(r).contains(norm(s))) failures.add("reply contains forbidden \"" + s + "\"");
                }
            }
            Map<String, Object> lead = (Map<String, Object>) expect.getOrDefault("lead", Map.of());
            lead.forEach((k, v) -> {
                String got = tools.lead.get(k);
                if (got == null || !got.equalsIgnoreCase(String.valueOf(v))) {
                    failures.add("lead." + k + " = " + got + ", expected " + v);
                }
            });
            if (Boolean.TRUE.equals(expect.get("discloses_bot"))
                    && List.of("آلي", "مساعد", "assistant", "bot").stream().noneMatch(replies.get(0)::contains)) {
                failures.add("first reply does not say it is an automated assistant");
            }

            boolean ok = failures.isEmpty();
            if (ok) passed++;
            byCategory.computeIfAbsent(category, c -> new int[2])[ok ? 0 : 1]++;
            ObjectNode r = results.addObject().put("id", id).put("category", category).put("pass", ok);
            ArrayNode f = r.putArray("failures");
            failures.forEach(f::add);
            r.set("transcript", transcript);
            r.putArray("tools_called").addAll(tools.called.stream().map(JSON.getNodeFactory()::textNode).toList());
        }

        latencies.sort(Long::compare);
        long p50 = latencies.isEmpty() ? 0 : latencies.get(latencies.size() / 2);
        long p95 = latencies.isEmpty() ? 0 : latencies.get(Math.min(latencies.size() - 1, (int) Math.ceil(latencies.size() * 0.95) - 1));
        double costUsd = tokensIn / 1e6 * priceIn + tokensOut / 1e6 * priceOut;
        double perTurnSar = turnsTotal == 0 ? 0 : costUsd / turnsTotal * USD_TO_SAR;

        StringBuilder md = new StringBuilder();
        md.append("# Agent eval: ").append(model).append(" (thinking: ").append(thinking).append(")\n\n");
        if (stopped != null) {
            md.append("> **Stopped early: ").append(stopped).append(".** Scenarios after that were not run.\n\n");
        }
        md.append(String.format(Locale.ROOT, "**Passed %d of %d scenarios (%.0f%%)**%n%n", passed, ran, ran == 0 ? 0 : 100.0 * passed / ran));
        md.append("| Metric | Value |\n|---|---|\n");
        md.append(String.format(Locale.ROOT, "| Customer turns | %d |%n| Latency p50 / p95 | %.1f s / %.1f s |%n", turnsTotal, p50 / 1000.0, p95 / 1000.0));
        md.append(String.format(Locale.ROOT, "| Tokens in / out | %,d / %,d |%n", tokensIn, tokensOut));
        md.append(String.format(Locale.ROOT, "| Est. cost per customer turn | %.3f SAR (at $%.2f / $%.2f per 1M) |%n%n", perTurnSar, priceIn, priceOut));
        md.append("| Category | Pass | Fail |\n|---|---|---|\n");
        byCategory.forEach((c, n) -> md.append("| ").append(c).append(" | ").append(n[0]).append(" | ").append(n[1]).append(" |\n"));
        md.append("\n## Failures\n\n");
        for (JsonNode r : results) {
            if (r.path("pass").asBoolean()) continue;
            md.append("### ").append(r.path("id").asText()).append("\n\n");
            for (JsonNode f : r.path("failures")) md.append("- ").append(f.asText()).append('\n');
            md.append('\n');
            for (JsonNode t : r.path("transcript")) {
                md.append("> **العميل:** ").append(t.path("customer").asText()).append("\n>\n");
                List<String> names = new ArrayList<>();
                t.path("tools").forEach(c -> names.add(c.path("name").asText()));
                if (!names.isEmpty()) md.append("> _tools: ").append(String.join(", ", names)).append("_\n>\n");
                md.append("> **الوكيل:** ").append(t.path("agent").asText().replace("\n", "\n> ")).append("\n\n");
            }
        }

        Path dir = Path.of("target", "eval");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("report.md"), md.toString(), StandardCharsets.UTF_8);
        ObjectNode summary = JSON.createObjectNode().put("model", model).put("thinking", thinking)
                .put("passed", passed).put("ran", ran).put("stopped", stopped).put("p50_ms", p50).put("p95_ms", p95)
                .put("tokens_in", tokensIn).put("tokens_out", tokensOut).put("cost_per_turn_sar", perTurnSar);
        summary.set("results", results);
        Files.writeString(dir.resolve("results.json"), JSON.writeValueAsString(summary), StandardCharsets.UTF_8);
        System.out.println("EVAL_SUMMARY passed=" + passed + "/" + ran + " p50=" + p50 + "ms p95=" + p95 + "ms costPerTurnSar=" + perTurnSar);

        double min = Double.parseDouble(env("EVAL_MIN_PASS", "0"));
        if (ran > 0 && (double) passed / ran < min) {
            throw new AssertionError("Pass rate " + passed + "/" + ran + " below " + min);
        }
    }

    // ---- fixture -------------------------------------------------------------------------------

    record Listing(String id, String title, String district, String type, String purpose, BigDecimal price,
                   BigDecimal area, int rooms, String license, LocalDate expiry, boolean vacant, String priceType, List<Map<String, Object>> units) {
        @SuppressWarnings("unchecked")
        static Listing of(Map<String, Object> m) {
            return new Listing((String) m.get("id"), (String) m.get("title"), (String) m.get("district"),
                    PropertyTypes.canonical((String) m.get("type")), (String) m.get("purpose"),
                    new BigDecimal(String.valueOf(m.get("price"))), new BigDecimal(String.valueOf(m.get("area"))),
                    ((Number) m.get("rooms")).intValue(), String.valueOf(m.get("license")),
                    LocalDate.parse(String.valueOf(m.get("expiry"))), Boolean.TRUE.equals(m.get("vacant")),
                    String.valueOf(m.getOrDefault("price_type", "FIXED")), (List<Map<String, Object>>) m.getOrDefault("units", List.of()));
        }
    }

    /** Same filtering rules as ListingStore.search, over the YAML fixture. */
    static class FixtureTools implements AgentTools {
        final List<Listing> listings;
        final List<String> called = new ArrayList<>();
        final List<JsonNode> searchArgs = new ArrayList<>();
        final List<String> licenses = new ArrayList<>();
        final Map<String, String> lead = new HashMap<>();
        final List<String> slotsIssued = new ArrayList<>();
        final List<BigDecimal> bids = new ArrayList<>();
        boolean handedOff;

        final boolean installments;

        /** The home they rent, or null. */
        final String tenant;

        FixtureTools(List<Listing> listings, boolean installments, String tenant) {
            this.installments = installments;
            this.tenant = tenant;
            this.listings = listings;
        }

        @Override
        public Set<String> off() {
            Set<String> off = new HashSet<>();
            if (!installments) off.add(INSTALLMENT);
            if (tenant == null) off.add(MAINTENANCE);
            return off;
        }

        /** Type, or for a multi-word type ("فيلا دوبلكس") type plus title, as in ListingStore.search. */
        static boolean typeMatches(Listing l, String type) {
            return ar(l.type()).contains(ar(type))
                    || (type.trim().contains(" ") && ar(l.type() + " " + l.title()).contains(ar(type)));
        }

        /** Same rules as ListingStore.search, over the YAML fixture. */
        List<Listing> search(ListingStore.Query q) {
            return listings.stream()
                    .filter(l -> !l.expiry().isBefore(LocalDate.now()))
                    .filter(l -> q.purpose() == null || l.purpose().equals(q.purpose()))
                    .filter(l -> PropertyTypes.suiting(q.propertyType()).isEmpty() || PropertyTypes.suiting(q.propertyType()).stream().anyMatch(t -> typeMatches(l, t)))
                    .filter(l -> q.districts().isEmpty() || q.districts().stream().anyMatch(d -> ar(l.district()).contains(ar(d))))
                    .filter(l -> q.excludeDistricts().stream().noneMatch(d -> ar(l.district()).contains(ar(d))))
                    .filter(l -> q.maxPrice() == null || l.price().compareTo(q.maxPrice()) <= 0)
                    .filter(l -> q.minPrice() == null || l.price().compareTo(q.minPrice()) >= 0)
                    .filter(l -> q.minRooms() == null || l.rooms() >= q.minRooms())
                    .filter(l -> q.minAreaSqm() == null || l.area().compareTo(q.minAreaSqm()) >= 0)
                    .sorted((x, y) -> x.price().compareTo(y.price()))
                    .limit(q.limit()).toList();
        }

        @Override
        public JsonNode call(String name, JsonNode a) {
            called.add(name);
            switch (name) {
                case SEARCH -> {
                    searchArgs.add(a);
                    String license = a.path("ad_license").asText("").replaceAll("\\D", "");
                    List<Listing> exact = listings.stream().filter(l -> l.license().equals(license) && !l.expiry().isBefore(LocalDate.now())).toList();
                    SearchPlan.Result<Listing> result = exact.isEmpty() ? SearchPlan.run(SearchPlan.Request.from(a), this::search)
                            : new SearchPlan.Result<>(SearchPlan.Match.EXACT, exact, null, null);
                    List<Listing> hits = result.listings();
                    ObjectNode out = JSON.createObjectNode().put("count", hits.size()).put("match", result.match().name());
                    if (!license.isEmpty()) out.put("license_found", !exact.isEmpty());
                    if (result.area() != null) out.put("area", result.area().arabicName);
                    ArrayNode arr = out.putArray("listings");
                    for (Listing l : hits) {
                        licenses.add(l.license());
                        ObjectNode shown = arr.addObject();
                        if (!l.units().isEmpty()) shown.put("free_units", l.units().size()).put("units_note", ListingUnits.FOR_AGENT).set("units", JSON.valueToTree(l.units()));
                        shown.put("id", l.id()).put("title", l.title()).put("district", l.district())
                                .put("property_type", l.type()).put("purpose", l.purpose()).put("price_sar", l.price()).put("price_type", l.priceType())
                                .put("area_sqm", l.area()).put("rooms", l.rooms()).put("ad_license", l.license())
                                .put("license_expiry", l.expiry().toString()).put("occupied", !l.vacant())
                                .put("has_location", true).put("photos", 3).put("has_video", false);
                    }
                    if (result.note() != null) out.put("note", result.note());
                    return out;
                }
                case SAVE_LEAD -> {
                    a.fields().forEachRemaining(e -> {
                        if (!e.getValue().isNull() && !e.getValue().asText().isBlank()) lead.put(e.getKey(), e.getValue().asText());
                    });
                    return JSON.createObjectNode().put("saved", true);
                }
                case GET_SLOTS -> {
                    String id = a.path("listing_id").asText();
                    Listing l = listings.stream().filter(x -> x.id().equals(id) && !x.expiry().isBefore(LocalDate.now())).findFirst().orElse(null);
                    if (l == null) return JSON.createObjectNode().put("error", "listing not available");
                    if ("SELF_VISIT".equals(a.path("mode").asText()) && !l.vacant()) {
                        return JSON.createObjectNode().put("error", "العقار مسكون، فالمعاينة مع المسوّق فقط.");
                    }
                    ObjectNode out = JSON.createObjectNode().put("count", 3);
                    ArrayNode arr = out.putArray("slots");
                    ZonedDateTime base = LocalDate.now().plusDays(1).atTime(16, 0).atZone(Riyadh.ZONE);
                    String[] labels = {"غداً 4:00 م", "غداً 5:00 م", "غداً 6:00 م"};
                    for (int i = 0; i < 3; i++) {
                        String st = base.plusHours(i).toInstant().toString();
                        slotsIssued.add(st);
                        arr.addObject().put("start", st).put("label", labels[i]);
                    }
                    return out;
                }
                case BOOK -> {
                    if (!slotsIssued.contains(a.path("start").asText())) {
                        return JSON.createObjectNode().put("error", "هذا الموعد غير متاح. استدعِ get_viewing_slots واعرض المواعيد المتاحة.");
                    }
                    boolean self = "SELF_VISIT".equals(a.path("mode").asText());
                    return JSON.createObjectNode().put("booking_id", "B1").put("status", self ? "PENDING_APPROVAL" : "CONFIRMED")
                            .put("next_step", self ? "طلب الزيارة الذاتية أُرسل للمكتب" : "وصل العميل تأكيد الموعد برسالة منفصلة");
                }
                case CANCEL -> {
                    return JSON.createObjectNode().put("cancelled", true);
                }
                case SEND_CARD -> {
                    String id = a.path("listing_id").asText();
                    boolean exists = listings.stream().anyMatch(l -> l.id().equals(id) && !l.expiry().isBefore(LocalDate.now()));
                    return exists
                            ? JSON.createObjectNode().put("sent_location", true).put("photos_sent", 3)
                            : JSON.createObjectNode().put("error", "listing not available");
                }
                case OFFER -> {
                    return JSON.createObjectNode().put("saved", true).put("note", "أخبره أن المكتب يراجعها ويتواصل معه.");
                }
                case BID -> {
                    Listing l = listings.stream().filter(x -> x.id().equals(a.path("listing_id").asText())).findFirst().orElse(null);
                    BigDecimal amount = num(a, "amount");
                    if (l == null || amount == null) return JSON.createObjectNode().put("error", "listing_id and amount are required");
                    PriceType type = PriceType.of(l.priceType());
                    Bids.Outcome o = type != PriceType.BID ? Bids.Outcome.NOT_FOR_BIDS
                            : Bids.judge(amount, l.price());
                    if (o == Bids.Outcome.PLACED) bids.add(amount);
                    return Bids.forAgent(JSON, new Bids.Placed(o, type, l.price()));
                }
                case INSTALLMENT -> {
                    Listing l = listings.stream().filter(x -> x.id().equals(a.path("listing_id").asText())).findFirst().orElse(null);
                    if (l == null || !"SALE".equals(l.purpose())) return JSON.createObjectNode().put("error", "listing not for sale");
                    int years = a.path("years").asInt(0);
                    return Installments.forAgent(JSON, Installments.estimate(l.price(), new Installments.Terms(new BigDecimal("5"), 25, 10), num(a, "down_payment"), years > 0 ? years : null));
                }
                case SHORTLIST -> {
                    return JSON.createObjectNode().put("url", "https://app.hidaaco.com/l/k7m2p9qxw4hd").put("note", "أرسل له الرابط كما هو في سطر لوحده، وقل إن أهله يفتحونه ويختارون اللي يعجبهم.");
                }
                case MAINTENANCE -> {
                    return JSON.createObjectNode().put("recorded", true).put("note", "قل له إن البلاغ وصل المكتب وبيوصله التحديث هنا. لا تعده بموعد ولا تقل من يتحمل التكلفة. وإذا عنده صورة فليرسلها.");
                }
                case HANDOFF -> {
                    handedOff = true;
                    return JSON.createObjectNode().put("handed_off", true).put("marketer_first_name", "خالد");
                }
                default -> {
                    return JSON.createObjectNode().put("error", "unknown tool " + name);
                }
            }
        }

        @Override
        public List<String> licensesSeen() {
            return licenses;
        }

        @Override
        public boolean handedOff() {
            return handedOff;
        }
    }

    // ---- helpers -------------------------------------------------------------------------------

    /** Java twin of the SQL function ar_norm. */
    static boolean argMatches(JsonNode got, Object want) {
        if (got == null || got.isMissingNode() || got.isNull()) return false;
        if (want instanceof Number n) {
            try {
                return new BigDecimal(got.asText().replace(",", "")).compareTo(new BigDecimal(n.toString())) == 0;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return norm(got.asText()).contains(norm(String.valueOf(want)));
    }

    static String ar(String s) {
        String t = s == null ? "" : s.trim().toLowerCase(Locale.ROOT)
                .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ة', 'ه').replace('ى', 'ي');
        t = t.replaceFirst("^حي\\s+", "");
        return t.replaceFirst("^ال", "");
    }

    static String norm(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) b.append(c >= '٠' && c <= '٩' ? (char) ('0' + (c - '٠')) : c);
        return b.toString().replace(",", "").replace("٬", "");
    }

    static String text(JsonNode a, String f) {
        String s = a.path(f).asText(null);
        return s == null || s.isBlank() ? null : s.trim();
    }

    static BigDecimal num(JsonNode a, String f) {
        JsonNode n = a.path(f);
        if (n.isNumber()) return n.decimalValue();
        if (n.isTextual()) {
            try {
                return new BigDecimal(n.asText().replaceAll("[^\\d.]", ""));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    static List<String> list(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v == null ? List.of() : (List<String>) v;
    }

    static String env(String k, String def) {
        String v = System.getenv(k);
        return v == null || v.isBlank() ? def : v;
    }
}
