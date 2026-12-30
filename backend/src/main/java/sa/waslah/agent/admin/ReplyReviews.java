package sa.waslah.agent.admin;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Download;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.llm.Llm;
import sa.waslah.agent.office.Offices;
import sa.waslah.agent.tenant.TenantContext;

/**
 * Reply quality for the Hidaa team (portal /ops → مراجعة الردود): customer conversations in a date range with rule
 * flags and AI review results, the AI review itself (run in small batches so each request stays short), one
 * conversation's masked transcript, and an export of the conversations as CSV or JSON Lines. Customers are masked
 * everywhere ({@link Redactor}); every view, review and export is written to the audit log.
 */
@Service
public class ReplyReviews {

    private static final Logger log = LoggerFactory.getLogger(ReplyReviews.class);

    static final int MAX_DAYS = 92;

    static final int MAX_CONVERSATIONS = 3000;

    static final int MAX_BATCH = 5;

    public record RunRequest(UUID officeId, String from, String to, Integer batch) {
    }

    record Office(UUID id, String name) {
    }

    record Range(LocalDate from, LocalDate to) {
        Instant start() {
            return from.atStartOfDay(Riyadh.ZONE).toInstant();
        }

        Instant end() {
            return to.plusDays(1).atStartOfDay(Riyadh.ZONE).toInstant();
        }
    }

    private final Offices offices;
    private final JdbcClient jdbc;
    private final OpsAudit audit;
    private final ConversationArchive archive;
    private final AgentReviewService reviews;
    private final ConversationExport files;

    public ReplyReviews(Offices offices, JdbcClient jdbc, OpsAudit audit, ConversationArchive archive,
                        AgentReviewService reviews, ConversationExport files) {
        this.offices = offices;
        this.jdbc = jdbc;
        this.audit = audit;
        this.archive = archive;
        this.reviews = reviews;
        this.files = files;
    }

    Map<String, Object> list(UUID officeId, String from, String to) {
        Range range = range(from, to);
        List<CheckedConversation> all = checked(officeId, range, 1000);
        Map<String, Integer> byFlag = new LinkedHashMap<>(), byIssue = new LinkedHashMap<>();
        int flagged = 0, reviewed = 0, issues = 0, scoreSum = 0;
        for (CheckedConversation c : all) {
            if (!c.flags().isEmpty()) flagged++;
            for (AgentReviewService.Flag f : c.flags()) byFlag.merge(f.code(), 1, Integer::sum);
            if (c.review() != null) {
                reviewed++;
                scoreSum += c.review().score();
                if (c.review().verdict() == AgentReviewService.Verdict.ISSUE) issues++;
                for (JsonNode i : c.review().issues()) byIssue.merge(i.path("type").asText("OTHER"), 1, Integer::sum);
            }
        }
        List<Map<String, Object>> rows = all.stream()
                .sorted(Comparator.comparingInt(CheckedConversation::rank)
                        .thenComparing(c -> c.conv().lastMessageAt() == null ? Instant.EPOCH : c.conv().lastMessageAt(), Comparator.reverseOrder()))
                .limit(500)
                .map(ConversationViews::row)
                .toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", range.from().toString());
        out.put("to", range.to().toString());
        out.put("conversations", all.size());
        out.put("withAgentReplies", all.stream().filter(c -> c.conv().agentReplies() > 0).count());
        out.put("flagged", flagged);
        out.put("reviewed", reviewed);
        out.put("issues", issues);
        out.put("avgScore", reviewed == 0 ? null : Math.round(scoreSum * 10.0 / reviewed) / 10.0);
        out.put("toReview", all.stream().filter(c -> c.conv().agentReplies() > 0 && (c.review() == null || c.stale())).count());
        out.put("byFlag", byFlag);
        out.put("byIssue", byIssue);
        out.put("rows", rows);
        out.put("offices", offices(null).stream().map(o -> Map.of("id", o.id(), "name", o.name())).toList());
        return out;
    }

    /**
     * Reviews up to {@code batch} (at most 5) conversations that have agent replies and no current review, flagged
     * ones first. The console calls this repeatedly until it has the sample it asked for.
     */
    Map<String, Object> run(RunRequest r) {
        Range range = range(r == null ? null : r.from(), r == null ? null : r.to());
        int batch = Math.max(1, Math.min(MAX_BATCH, r == null || r.batch() == null ? MAX_BATCH : r.batch()));
        List<CheckedConversation> todo = checked(r == null ? null : r.officeId(), range, 1000).stream()
                .filter(c -> c.conv().agentReplies() > 0 && (c.review() == null || c.stale()))
                .sorted(Comparator.comparingInt((CheckedConversation c) -> c.flags().isEmpty() ? 1 : 0)
                        .thenComparing(c -> c.conv().lastMessageAt() == null ? Instant.EPOCH : c.conv().lastMessageAt(), Comparator.reverseOrder()))
                .toList();
        List<Map<String, Object>> done = new ArrayList<>();
        int failed = 0;
        String error = null;
        for (CheckedConversation c : todo) {
            if (done.size() >= batch || failed >= 2) break;
            try {
                AgentReviewService.Review rv = TenantContext.call(c.conv().officeId(), () -> reviews.review(c.conv()));
                done.add(Map.of("conversationId", c.conv().id(), "score", rv.score(), "verdict", rv.verdict()));
            } catch (Llm.LlmException e) {
                failed++;
                error = e.getMessage();
                log.warn("AI review failed for conversation {}: {}", c.conv().id(), e.getMessage());
            }
        }
        if (!done.isEmpty()) {
            audit.record("AI_REVIEW", r == null ? null : r.officeId(), null, done.size() + " conversations, " + range.from() + " – " + range.to());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("reviewed", done);
        out.put("failed", failed);
        out.put("error", error);
        out.put("remaining", Math.max(0, todo.size() - done.size() - failed));
        return out;
    }

    /** One conversation, masked, with its flags and latest AI review. */
    Map<String, Object> conversation(UUID officeId, UUID id) {
        Office office = offices(officeId).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("no_office", "المكتب غير موجود."));
        CheckedConversation c = TenantContext.call(officeId, () -> archive.load(officeId, office.name(), id)
                .map(conv -> new CheckedConversation(conv, reviews.flags(conv, Instant.now()), reviews.latest(id).orElse(null))))
                .orElseThrow(() -> ApiException.notFound("no_conversation", "المحادثة غير موجودة."));
        audit.record("CONVERSATION_VIEWED", officeId, c.conv().customer(), null);
        Map<String, Object> out = ConversationViews.row(c);
        out.put("lead", c.conv().lead());
        out.put("handoffs", c.conv().handoffs().stream().map(h -> Map.of("at", h.at().toString(), "reason", h.reason(),
                "summary", h.summary() == null ? "" : h.summary())).toList());
        out.put("bookings", c.conv().bookings());
        out.put("withMarketer", c.conv().withMarketer());
        out.put("flagList", c.flags());
        out.put("messages", c.conv().messages().stream().map(ConversationViews::message).toList());
        return out;
    }

    /** Conversations in the range as CSV (one row per message, opens in Excel) or JSON Lines (one conversation per line). */
    Download export(UUID officeId, String from, String to, String format) {
        boolean csv = !"jsonl".equalsIgnoreCase(format);
        Range range = range(from, to);
        List<CheckedConversation> all = checked(officeId, range, MAX_CONVERSATIONS);
        audit.record("EXPORT", officeId, csv ? "csv" : "jsonl", all.size() + " conversations, " + range.from() + " – " + range.to());
        String name = "hidaa-conversations-" + range.from() + "-" + range.to();
        return csv ? Download.csv(name, files.csv(all)) : Download.jsonLines(name, files.jsonl(all));
    }

    private List<CheckedConversation> checked(UUID officeId, Range range, int limit) {
        List<CheckedConversation> out = new ArrayList<>();
        Instant now = Instant.now();
        for (Office o : offices(officeId)) {
            if (out.size() >= limit) break;
            int left = limit - out.size();
            out.addAll(TenantContext.call(o.id(), () -> {
                List<CheckedConversation> list = new ArrayList<>();
                for (UUID id : archive.ids(range.start(), range.end(), left)) {
                    archive.load(o.id(), o.name(), id).ifPresent(conv ->
                            list.add(new CheckedConversation(conv, reviews.flags(conv, now), reviews.latest(id).orElse(null))));
                }
                return list;
            }));
        }
        return out;
    }

    private Range range(String from, String to) {
        LocalDate today = Riyadh.today();
        LocalDate t, f;
        try {
            t = to == null || to.isBlank() ? today : LocalDate.parse(to);
            f = from == null || from.isBlank() ? t.minusDays(6) : LocalDate.parse(from);
        } catch (RuntimeException e) {
            throw ApiException.badRequest("bad_date", "التاريخ بصيغة 2026-11-03.");
        }
        if (f.isAfter(t)) throw ApiException.badRequest("bad_range", "تاريخ البداية بعد النهاية.");
        if (f.plusDays(MAX_DAYS).isBefore(t)) throw ApiException.badRequest("range_too_long", "الفترة 92 يوماً على الأكثر.");
        return new Range(f, t);
    }

    private List<Office> offices(UUID only) {
        List<UUID> ids = only != null ? List.of(only) : offices.ids();
        List<Office> out = new ArrayList<>();
        for (UUID id : ids) {
            Optional<String> name = TenantContext.call(id, () -> jdbc.sql("select name from offices").query(String.class).optional());
            name.ifPresent(n -> out.add(new Office(id, n)));
        }
        out.sort(Comparator.comparing(Office::name));
        return out;
    }
}
