package sa.waslah.agent.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;

/**
 * Plans from the home page: priced per conversation. A conversation is one customer the agent answered,
 * counted once per 24 hours however many messages it takes. Over the allowance, BASIC and GROWTH bill
 * 0.50 SAR per conversation; STARTER hands new conversations to the office instead.
 */
@Component
public class PlanLimits {

    public enum Plan {
        STARTER("البداية", new BigDecimal("199"), new BigDecimal("1990"), 100, 1, 1, null),
        BASIC("الأساسي", new BigDecimal("499"), new BigDecimal("4990"), 500, 1, 1, new BigDecimal("0.50")),
        GROWTH("النمو", new BigDecimal("999"), new BigDecimal("9990"), 2_000, 5, 5, new BigDecimal("0.50"));

        public final String arabicName;
        public final BigDecimal monthlySar;
        public final BigDecimal annualSar;
        public final int includedConversations;
        public final int marketers;
        public final int whatsappNumbers;
        /** Null: no overage; new conversations over the allowance go to the office. */
        public final BigDecimal overagePerConversationSar;

        Plan(String arabicName, BigDecimal monthlySar, BigDecimal annualSar, int includedConversations, int marketers,
             int whatsappNumbers, BigDecimal overagePerConversationSar) {
            this.arabicName = arabicName;
            this.monthlySar = monthlySar;
            this.annualSar = annualSar;
            this.includedConversations = includedConversations;
            this.marketers = marketers;
            this.whatsappNumbers = whatsappNumbers;
            this.overagePerConversationSar = overagePerConversationSar;
        }

        public BigDecimal price(Cycle cycle) {
            return cycle == Cycle.ANNUAL ? annualSar : monthlySar;
        }

        /** What it brings in a month: a year's payment counts as a twelfth. */
        public BigDecimal perMonth(Cycle cycle) {
            return cycle == Cycle.MONTHLY ? monthlySar : annualSar.divide(BigDecimal.valueOf(cycle.months), 2, RoundingMode.HALF_UP);
        }

        public boolean handsOverAtLimit() {
            return overagePerConversationSar == null;
        }
    }

    /**
     * What a plan adds, by the first plan that has it. البداية answers every customer; الأساسي goes back to earlier ones;
     * النمو runs a team and keeps property owners informed. Reading what an office already has is never blocked, only
     * adding to it or having Hidaa act on it.
     */
    public enum Feature {
        REACH_OUT(Plan.BASIC, "الرسائل للعملاء السابقين"),
        MISSED_CALLS(Plan.BASIC, "الرد على المكالمات الفائتة"),
        OFFERS(Plan.BASIC, "عروض الملاك"),
        POSTS(Plan.BASIC, "صور النشر الجاهزة"),
        WAITLIST(Plan.BASIC, "زر «بلغني إذا توفر مثله»"),
        WANTED(Plan.BASIC, "منشورات «مطلوب»"),
        OLD_CUSTOMERS(Plan.BASIC, "عملاؤك السابقون من Excel"),
        ASSISTANT(Plan.BASIC, "مساعد المسوق على واتساب"),
        SOURCES(Plan.GROWTH, "من وين يجي العميل"),
        MARKETER_LOGINS(Plan.GROWTH, "دخول المسوقين"),
        ROUTING(Plan.GROWTH, "تحويل العميل إذا تأخر المسوق"),
        OWNER_REPORTS(Plan.GROWTH, "تقارير الملاك وصفحاتهم"),
        RENTALS(Plan.GROWTH, "تذكيرات عقود الإيجار"),
        ANALYTICS(Plan.GROWTH, "التحليلات الكاملة"),
        PRICE_ADVICE(Plan.GROWTH, "مقارنة سعرك بميزانيات العملاء"),
        COMMISSIONS(Plan.GROWTH, "العمولات"),
        PARTNERS(Plan.GROWTH, "التعاون بين المكاتب"),
        // Suggested inside the portal, where they would help; not in the packages' lists.
        OWNER_BIDS(Plan.GROWTH, "رد المالك على السوم من واتساب"),
        WHY_NOT(Plan.GROWTH, "أسباب العملاء بعد المعاينة"),
        MARKETER_DAY(Plan.GROWTH, "يوم المسوق على واتساب"),
        INSTALLMENTS(Plan.GROWTH, "القسط التقريبي"),
        DEPOSITS(Plan.GROWTH, "العربون"),
        NO_SHOWS(Plan.BASIC, "اللي ما حضر"),
        SHORTLISTS(Plan.BASIC, "قائمة العائلة"),
        AFTER_DEAL(Plan.BASIC, "بعد الصفقة"),
        OPEN_HOUSES(Plan.GROWTH, "يوم مفتوح"),
        MEDIATION(Plan.GROWTH, "عقد الوساطة"),
        RENT_PAYMENTS(Plan.GROWTH, "دفعات الإيجار"),
        MAINTENANCE(Plan.GROWTH, "بلاغات الصيانة"),
        UNITS(Plan.GROWTH, "عمارة بوحداتها");

        public final Plan from;
        public final String arabicName;

        Feature(Plan from, String arabicName) {
            this.from = from;
            this.arabicName = arabicName;
        }
    }

    /** What the office may use now: during the free trial, everything النمو has. */
    public record Access(Plan plan, boolean trial, boolean all) {
        public boolean has(Feature f) {
            return all || plan.compareTo(f.from) >= 0;
        }

        public List<String> features() {
            return Arrays.stream(Feature.values()).filter(this::has).map(Enum::name).toList();
        }
    }

    public Access access() {
        return jdbc.sql("select plan, subscription_status = 'TRIAL', full_features from offices")
                .query((rs, n) -> new Access(rs.getBoolean(2) ? Plan.GROWTH : Plan.valueOf(rs.getString(1)), rs.getBoolean(2), rs.getBoolean(3)))
                .optional().orElse(new Access(Plan.BASIC, false, false));
    }

    public boolean has(Feature f) {
        return access().has(f);
    }

    /** Refuses with the plan that has it. */
    public void require(Feature f) {
        if (!has(f)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "plan_required",
                    f.arabicName + " في باقة " + f.from.arabicName);
        }
    }

    public record Current(Plan plan, int marketers, int includedConversations) {
    }

    public record Usage(Plan plan, LocalDate periodStart, int conversations, int included, int overage, BigDecimal overageSar) {
        public int percent() {
            return included == 0 ? 0 : (int) Math.min(999, Math.round(100.0 * conversations / included));
        }
    }

    /** Agent outcomes that mean a customer got an answer. */
    static final String COUNTED = "('replied', 'fallback', 'voice_note')";

    private final JdbcClient jdbc;

    public PlanLimits(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Must run under the office's tenant. */
    public Current current() {
        Plan p = access().plan();
        return new Current(p, p.marketers, p.includedConversations);
    }

    /** The plan the office chose and is billed for. Limits and features go by {@link #access}, which counts the trial. */
    public Plan plan() {
        String p = jdbc.sql("select plan from offices").query(String.class).optional().orElse("BASIC");
        return Plan.valueOf(p);
    }

    /** Holds the office's row until the transaction ends, so two requests cannot both take the last place a plan allows. */
    public void lockOffice() {
        jdbc.sql("select id from offices for update").query(UUID.class).list();
    }

    /** Opens a billable conversation unless this chat already has one from the last 24 hours. */
    public void countConversation(UUID officeId, UUID conversationId) {
        jdbc.sql("""
                insert into agent_sessions (office_id, conversation_id)
                select ?, ? where not exists (
                    select 1 from agent_sessions where conversation_id = ? and started_at > now() - interval '24 hours')""")
                .params(officeId, conversationId, conversationId).update();
    }

    public boolean hasOpenConversation(UUID conversationId) {
        return jdbc.sql("select exists(select 1 from agent_sessions where conversation_id = ? and started_at > now() - interval '24 hours')")
                .param(conversationId).query(Boolean.class).single();
    }

    /** STARTER at its allowance: a chat without an open conversation is handed to the office. */
    public boolean mustHandOver(UUID conversationId) {
        Plan p = access().plan();
        if (!p.handsOverAtLimit()) return false;
        return usageThisMonth().conversations() >= p.includedConversations && !hasOpenConversation(conversationId);
    }

    public Usage usageThisMonth() {
        LocalDate start = Riyadh.today().withDayOfMonth(1);
        return usageBetween(start, Riyadh.today().plusDays(1));
    }

    public Usage usageSince(LocalDate start) {
        return usageBetween(start, Riyadh.today().plusDays(1));
    }

    /** Conversations started from {@code start} (inclusive) to {@code end} (exclusive), Riyadh days. */
    public Usage usageBetween(LocalDate start, LocalDate end) {
        Plan p = access().plan();
        ZonedDateTime from = start.atStartOfDay(Riyadh.ZONE);
        int n = jdbc.sql("select count(*) from agent_sessions where started_at >= greatest(?, (select counted_from from offices)) and started_at < ?")
                .params(Timestamp.from(from.toInstant()), Timestamp.from(end.atStartOfDay(Riyadh.ZONE).toInstant()))
                .query(Integer.class).single();
        int over = p.handsOverAtLimit() ? 0 : Math.max(0, n - p.includedConversations);
        BigDecimal sar = p.handsOverAtLimit() ? BigDecimal.ZERO : p.overagePerConversationSar.multiply(BigDecimal.valueOf(over));
        return new Usage(p, start, n, p.includedConversations, over, sar);
    }

    /** Agent replies to one conversation since midnight Riyadh time (abuse cap). */
    public int repliesTodayInConversation(UUID conversationId) {
        ZonedDateTime from = Riyadh.today().atStartOfDay(Riyadh.ZONE);
        return jdbc.sql("select count(*) from agent_runs where conversation_id = ? and outcome in " + COUNTED + " and created_at >= ?")
                .params(conversationId, Timestamp.from(from.toInstant()))
                .query(Integer.class).single();
    }
}
