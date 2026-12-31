package sa.waslah.agent.whatsapp;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.config.ReportProperties;
import sa.waslah.agent.config.WaslahProperties;
import sa.waslah.agent.tenant.TenantContext;

/**
 * The four Utility templates Hidaa sends outside WhatsApp's 24-hour window, created on each office's own WhatsApp
 * Business account when it connects (a template only works on the account it was approved on). Meta reviews them,
 * usually within minutes; until one is APPROVED the message is not sent and the office is alerted, as before.
 * Parameter order is fixed by the callers, so a changed wording needs a new name (bump the _v suffix) and must keep
 * the same parameters: the next sync creates the new version on every account, and the previous approved version is
 * still sent until Meta approves the new one. Office-side methods run under the office's tenant.
 */
@Service
public class WaTemplates {

    private static final Logger log = LoggerFactory.getLogger(WaTemplates.class);
    static final String LANGUAGE = "ar";
    /** How stale a PENDING status may be before a send re-checks it with Meta. */
    static final Duration RECHECK = Duration.ofMinutes(10);

    /** The buttons under a viewing's reminder. At most 20 letters each. */
    public static final String COMING = "جاي", ANOTHER_TIME = "أبي وقت ثاني";
    /** Under the renewal question, a bid sent to the owner, and the question after a viewing. */
    public static final String RENEW = "أبي أجدد", LEAVE = "ما أبي أجدد", AGREE = "موافق", DISAGREE = "مو موافق", MY_PRICE = "يناسبني سعر ثاني",
            WHY_PRICE = "السعر", WHY_PLACE = "الموقع", WHY_HOME = "العقار نفسه", MY_DAY = "تفاصيل يومي", RESCHEDULE = "نرتب وقت ثاني", NOT_ANYMORE = "ما عاد أبيه", WILL_COME = "بحضر", CANNOT = "ما أقدر",
            RENEW_CONTRACT = "نجدد العقد", STOP_CONTRACT = "ما ودي أجدد", PAID = "دفعت";

    public enum Kind {
        HANDOFF("تنبيه المسوق", "hidaa_handoff_v1",
                "عميل جديد يحتاجك: {{1}}. ملخص طلبه: {{2}}. افتح المحادثة من واتساب المكتب.",
                List.of("أبو فهد", "يبحث عن فيلا في النرجس بحدود مليونين، الدفع كاش")),
        REMINDER("تذكير الموعد", "hidaa_reminder_v2",
                "أهلاً {{1}}، نذكّرك بموعد معاينة {{2}}، والموعد {{3}}. لتغيير الموعد رد على هذه الرسالة.",
                List.of("أبو فهد", "فيلا درج داخلي في النرجس", "الثلاثاء الساعة 5:00 م"), "UTILITY", COMING, ANOTHER_TIME),
        FOLLOWUP("تقييم المعاينة", "hidaa_followup_v2",
                "أهلاً {{1}}، كيف كانت زيارتك لـ{{2}}؟ قيّمها برقم من 1 إلى 5، وإذا عندك ملاحظة اكتبها معه.",
                List.of("أبو فهد", "فيلا درج داخلي")),
        REPORT("التقرير اليومي", "hidaa_daily_report_v1",
                "تقرير {{1}} ليوم {{2}} من حداء: استفسارات {{3}}، عملاء جادون {{4}}، مواعيد حُجزت {{5}}، مواعيد الغد {{6}}، "
                        + "تحويلات {{7}}، رسائل بعد الدوام {{8}}. التفاصيل في لوحة حداء.",
                List.of("مكتب الأفق", "الأحد 2 نوفمبر", "14", "5", "3", "2", "1", "6")),
        /** A new listing that fits what a past customer asked for. Marketing: Meta charges it as such. */
        NEW_LISTING("عقار جديد", "hidaa_new_listing_v1",
                "أهلاً {{1}}، وصلنا عقار قد يناسب طلبك: {{2}} في {{3}} بسعر {{4}}. رد على هذه الرسالة ونرسل لك التفاصيل "
                        + "أو نحجز لك موعد معاينة. لإيقاف هذه الرسائل أرسل «إيقاف».",
                List.of("أبو فهد", "فيلا درج داخلي", "النرجس", "1,900,000 ريال"), "MARKETING"),
        /** A serious customer who stopped replying. */
        CHECKIN("المتابعة", "hidaa_checkin_v1",
                "أهلاً {{1}}، ما زلت تبحث عن {{2}}؟ رد على هذه الرسالة ونرسل لك أحدث ما لدينا. لإيقاف هذه الرسائل أرسل «إيقاف».",
                List.of("أبو فهد", "فيلا للشراء في النرجس"), "MARKETING"),
        /** To a property's owner, weekly: what happened with it. */
        OWNER_REPORT("تقرير المالك", "hidaa_owner_report_v1",
                "أهلاً {{1}}، تقرير عقارك {{2}} لآخر 7 أيام. عملاء عرضناه عليهم: {{3}}، عملاء وصلتهم الصور والموقع: {{4}}، "
                        + "معاينات محجوزة: {{5}}. للاستفسار رد على هذه الرسالة، ولإيقاف التقرير أرسل «إيقاف».",
                List.of("أبو فهد", "فيلا درج داخلي", "12", "5", "2")),
        /** A listing the customer saw is cheaper now. */
        PRICE_DROP("نزول السعر", "hidaa_price_drop_v1",
                "أهلاً {{1}}، نزل سعر {{2}} في {{3}} من {{4}} إلى {{5}}. رد على هذه الرسالة ونرسل لك التفاصيل أو نحجز لك "
                        + "موعد معاينة. لإيقاف هذه الرسائل أرسل «إيقاف».",
                List.of("أبو فهد", "فيلا درج داخلي", "النرجس", "2,100,000 ريال", "1,950,000 ريال"), "MARKETING"),
        /** To someone who called the office and got no answer. */
        MISSED_CALL("مكالمة لم يرد عليها", "hidaa_missed_call_v1",
                "أهلاً بك، اتصلت على {{1}} وما قدرنا نرد عليك. اكتب لنا هنا وش تحتاج ونخدمك مباشرة.",
                List.of("مكتب الأفق العقاري")),
        /** To a tenant or an owner before a rent contract ends. */
        RENEWAL("تجديد العقد", "hidaa_renewal_v2",
                "أهلاً {{1}}، عقد إيجار {{2}} ينتهي في {{3}}. هل ترغب في تجديده؟ رد على هذه الرسالة والمكتب يرتب معك.",
                List.of("أبو فهد", "شقة 12 في الياسمين", "28 فبراير 2027"), "UTILITY", RENEW, LEAVE),
        /** To a property's owner: a customer's bid, to accept, turn down or answer with a price. */
        OWNER_BID("سومة للمالك", "hidaa_owner_bid_v1",
                "أهلاً {{1}}، وصلت سومة على عقارك {{2}} بمبلغ {{3}}، والسوم الحالي {{4}}. اختر ردك، أو اكتب السعر اللي يناسبك.",
                List.of("أبو فهد", "أرض زاوية في العارض", "1,900,000 ريال", "1,800,000 ريال"), "UTILITY", AGREE, DISAGREE, MY_PRICE),
        /** To a customer who saw a property some days ago and went quiet. */
        WHY_NOT("سبب التوقف بعد المعاينة", "hidaa_why_not_v1",
                "أهلاً {{1}}، عاينت {{2}} وودنا نعرف رأيك. وش أكثر شيء ما ناسبك فيه؟",
                List.of("أبو فهد", "فيلا درج داخلي"), "UTILITY", WHY_PRICE, WHY_PLACE, WHY_HOME),
        /** To a marketer in the morning: today's viewings and who is waiting for them. */
        MARKETER_DAY("يوم المسوق", "hidaa_marketer_day_v1",
                "صباح الخير {{1}}، يومك فيه {{2}}: {{3}}. وينتظرون ردك: {{4}} من العملاء.",
                List.of("خالد", "معاينتان", "5:00 م فيلا في النرجس مع سعد، 7:00 م شقة في الملقا مع نورة", "2"), "UTILITY", MY_DAY),
        NO_SHOW("اللي ما حضر", "hidaa_no_show_v1", "أهلاً {{1}}، ما التقينا اليوم في معاينة {{2}}. نرتب لك وقت ثاني؟",
                List.of("أبو فهد", "فيلا درج داخلي في النرجس"), "UTILITY", RESCHEDULE, NOT_ANYMORE),
        AFTER_DEAL("بعد الصفقة", "hidaa_after_deal_v1", "أهلاً {{1}}، مبروك من {{2}}. رأيك يهمنا ويهم غيرك، تقدر تكتبه هنا: {{3}} وإذا تعرف أحد يدور عقار، أرسل له رقمنا.",
                List.of("أبو فهد", "مكتب الأفق العقاري", "https://g.page/r/abc/review"), "MARKETING"),
        OPEN_HOUSE("يوم مفتوح", "hidaa_open_house_v1", "أهلاً {{1}}، عندنا يوم مفتوح لـ{{2}}، والموعد {{3}}. تجي تشوفه بدون موعد؟",
                List.of("أبو فهد", "فيلا درج داخلي في النرجس", "السبت من 4:00 م إلى 6:00 م"), "MARKETING", WILL_COME, CANNOT),
        /** To a property's owner, before the contract ends. */
        MEDIATION("عقد الوساطة", "hidaa_mediation_v1", "أهلاً {{1}}، عقد الوساطة على {{2}} ينتهي {{3}}. خلاله: {{4}}. ودنا نكمل معك، وش رأيك؟",
                List.of("أبو فهد", "فيلا درج داخلي", "28 فبراير 2027", "شافه 41 عميل، و8 معاينات"), "UTILITY", RENEW_CONTRACT, STOP_CONTRACT),
        RENT_DUE("موعد دفعة الإيجار", "hidaa_rent_due_v1", "أهلاً {{1}}، دفعة إيجار {{2}} وقدرها {{3}} موعدها {{4}}. الدفع بالطريقة المتفق عليها في عقدك.",
                List.of("سعد", "شقة 12 في الياسمين", "15,000 ريال", "1 مارس 2027"), "UTILITY", PAID),
        RENT_PAID("وصول دفعة الإيجار للمالك", "hidaa_rent_paid_v1", "أهلاً {{1}}، سجل المكتب دفع إيجار {{2}} وقدره {{3}} لدفعة {{4}}. للاستفسار رد على هذه الرسالة.",
                List.of("أبو فهد", "شقة 12 في الياسمين", "15,000 ريال", "1 مارس 2027")),
        /** To the tenant or the owner. */
        MAINTENANCE("بلاغ الصيانة", "hidaa_maintenance_v1", "أهلاً {{1}}، تحديث على بلاغ الصيانة في {{2}}: {{3}}. للاستفسار رد على هذه الرسالة.",
                List.of("سعد", "شقة 12 في الياسمين", "الفني في الطريق"));

        /** What the office calls it. */
        public final String label;
        public final String templateName;
        public final String body;
        public final List<String> example;
        /** UTILITY or MARKETING, as Meta classifies it. */
        public final String category;
        /** Pressing one sends its words back as a message. */
        public final List<String> buttons;

        Kind(String label, String templateName, String body, List<String> example) {
            this(label, templateName, body, example, "UTILITY");
        }

        Kind(String label, String templateName, String body, List<String> example, String category, String... buttons) {
            this.buttons = List.of(buttons);
            this.label = label;
            this.templateName = templateName;
            this.body = body;
            this.example = example;
            this.category = category;
        }

        /** The message as it reads with these in it. */
        public String fill(List<String> params) {
            String t = body;
            for (int i = 0; i < params.size(); i++) t = t.replace("{{" + (i + 1) + "}}", params.get(i));
            return t;
        }
    }

    /** What to send: a template name and its language. */
    public record Resolved(String name, String language) {
    }

    private final JdbcClient jdbc;
    private final MetaGraphClient meta;
    private final WaAccounts accounts;
    private final WaslahProperties props;
    private final ReportProperties report;

    public WaTemplates(JdbcClient jdbc, MetaGraphClient meta, WaAccounts accounts, WaslahProperties props, ReportProperties report) {
        this.jdbc = jdbc;
        this.meta = meta;
        this.accounts = accounts;
        this.props = props;
        this.report = report;
    }

    /**
     * Creates the current version of each template this account does not have yet (or that failed before). Never
     * throws: a failure is stored as ERROR with Meta's reason and retried by the next sync. In mock mode the rows are
     * recorded as PENDING.
     */
    public void provision(WaAccounts.Account acct) {
        for (Kind k : Kind.values()) {
            Optional<TemplateStatus> status = currentStatus(acct.id(), k);
            if (status.isPresent() && status.get() != TemplateStatus.ERROR) continue;
            if (props.whatsapp().isMock()) {
                upsert(acct, k, TemplateStatus.PENDING.name(), null, null);
                continue;
            }
            try {
                String token = accounts.credentials(acct).accessToken();
                MetaGraphClient.TemplateState t = meta.createTemplate(acct.wabaId(), token, k.templateName, LANGUAGE, k.body, k.example, k.category, k.buttons);
                upsert(acct, k, t.status(), t.id(), t.rejectedReason());
            } catch (RuntimeException e) {
                log.warn("Template {} not created for account {}: {}", k.templateName, acct.id(), e.getMessage());
                upsert(acct, k, TemplateStatus.ERROR.name(), null, e.getMessage());
                // The same answer awaits the rest, and it is not about any of them.
                if (e instanceof ApiException a && MetaGraphClient.LINK_LOST.equals(a.code())) {
                    jdbc.sql("update wa_templates set reason = ? where wa_account_id = ? and status = 'ERROR'").params(e.getMessage(), acct.id()).update();
                    return;
                }
            }
        }
    }

    /** Asks Meta for the current status of every current-version template on this account that is not approved yet. */
    public void refresh(WaAccounts.Account acct) {
        if (props.whatsapp().isMock()) return;
        String token = accounts.credentials(acct).accessToken();
        for (Kind k : Kind.values()) {
            TemplateStatus status = currentStatus(acct.id(), k).orElse(null);
            if (status == null || status == TemplateStatus.ERROR || status == TemplateStatus.APPROVED) continue;
            try {
                meta.findTemplate(acct.wabaId(), token, k.templateName, LANGUAGE).ifPresentOrElse(
                        t -> upsert(acct, k, t.status(), t.id(), t.rejectedReason()),
                        () -> upsert(acct, k, TemplateStatus.ERROR.name(), null, "not found on the WhatsApp account"));
            } catch (RuntimeException e) {
                log.warn("Template {} status not refreshed for account {}: {}", k.templateName, acct.id(), e.getMessage());
            }
        }
    }

    /** Provisions missing templates and refreshes pending ones for every connected account of the current office. */
    public void syncOffice() {
        for (WaAccounts.Account a : accounts.connected()) {
            provision(a);
            refresh(a);
        }
    }

    /** Every 3 hours (Cloud Scheduler calls /internal/jobs/templates when scaled to zero). */
    @Scheduled(cron = "0 20 */3 * * *", zone = Riyadh.ID)
    public void syncAll() {
        for (UUID office : jdbc.sql("select distinct office_id from wa_phone_routes").query(UUID.class).list()) {
            try {
                TenantContext.run(office, this::syncOffice);
            } catch (RuntimeException e) {
                log.warn("Template sync failed for office {}: {}", office, e.getMessage());
            }
        }
    }

    /**
     * The template to send for {@code kind} from this account: its own approved current version, else its latest
     * approved earlier version (while the new wording is in review). A pending one is re-checked with Meta at most
     * every 10 minutes. Falls back to a name set in configuration (Hidaa's own number), else empty.
     */
    public Optional<Resolved> resolve(UUID waAccountId, Kind kind) {
        if (waAccountId != null) {
            Optional<Row> current = row(waAccountId, kind.templateName);
            if (current.isPresent() && current.get().status() == TemplateStatus.PENDING && !props.whatsapp().isMock()
                    && (current.get().checkedAt() == null || current.get().checkedAt().isBefore(Instant.now().minus(RECHECK)))) {
                accounts.byId(waAccountId).ifPresent(this::refresh);
                current = row(waAccountId, kind.templateName);
            }
            if (current.isPresent() && current.get().status() == TemplateStatus.APPROVED) {
                return Optional.of(new Resolved(current.get().name(), current.get().language()));
            }
            Optional<Resolved> previous = jdbc.sql("""
                            select name, language from wa_templates
                            where wa_account_id = ? and kind = ? and status = 'APPROVED' order by updated_at desc limit 1""")
                    .params(waAccountId, kind.name())
                    .query((rs, n) -> new Resolved(rs.getString(1), rs.getString(2))).optional();
            if (previous.isPresent()) return previous;
        }
        String configured = switch (kind) {
            case HANDOFF -> props.agent().handoffTemplate();
            case REMINDER -> props.agent().reminderTemplate();
            case FOLLOWUP -> props.agent().followUpTemplate();
            case REPORT -> report.template();
            case NEW_LISTING, CHECKIN, OWNER_REPORT, PRICE_DROP, MISSED_CALL, RENEWAL, OWNER_BID, WHY_NOT, MARKETER_DAY, NO_SHOW, AFTER_DEAL, OPEN_HOUSE, MEDIATION, RENT_DUE, RENT_PAID, MAINTENANCE -> null; // only the office's own approved templates
        };
        if (configured == null || configured.isBlank()) return Optional.empty();
        String lang = kind == Kind.REPORT ? report.templateLanguage() : props.agent().handoffTemplateLanguage();
        return Optional.of(new Resolved(configured, lang == null || lang.isBlank() ? LANGUAGE : lang));
    }

    /**
     * The current office's templates on its main number, one per kind, for the portal and the operator console: the one that is sent (approved, current version first), else the current version's review.
     */
    public List<Map<String, Object>> statuses() {
        return accounts.main().map(a -> statuses(a.id())).orElse(List.of());
    }

    /** Meta's word on this template for the main number, or null if it was never sent to them. */
    public String status(Kind kind) {
        return statuses().stream().filter(r -> kind.name().equals(r.get("kind"))).map(r -> (String) r.get("status")).findFirst().orElse(null);
    }

    /** The same for one number. */
    public List<Map<String, Object>> statuses(UUID account) {
        String current = String.join(",", Arrays.stream(Kind.values()).map(k -> k.templateName).toList());
        return jdbc.sql("""
                        select distinct on (kind) kind, name, status, reason, updated_at from wa_templates
                        where wa_account_id = ?
                        order by kind, (status = 'APPROVED') desc, (name = any(string_to_array(?, ','))) desc, updated_at desc""")
                .params(account, current)
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("kind", rs.getString(1));
                    m.put("name", rs.getString(2));
                    m.put("status", rs.getString(3));
                    m.put("reason", rs.getString(4));
                    m.put("updatedAt", rs.getTimestamp(5).toInstant().toString());
                    return m;
                }).list();
    }

    record Row(String name, String language, TemplateStatus status, Instant checkedAt) {
    }

    private Optional<Row> row(UUID waAccountId, String name) {
        return jdbc.sql("select name, language, status, checked_at from wa_templates where wa_account_id = ? and name = ?")
                .params(waAccountId, name)
                .query((rs, n) -> new Row(rs.getString(1), rs.getString(2), TemplateStatus.of(rs.getString(3)),
                        rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()))
                .optional();
    }

    /** The status of the current version of {@code k} on this account, if it was ever created. */
    private Optional<TemplateStatus> currentStatus(UUID waAccountId, Kind k) {
        return row(waAccountId, k.templateName).map(Row::status);
    }

    /** Records the current version of {@code k} on this account. */
    private void upsert(WaAccounts.Account acct, Kind k, String status, String metaId, String reason) {
        jdbc.sql("""
                insert into wa_templates (office_id, wa_account_id, kind, name, language, status, meta_id, reason, checked_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, now(), now())
                on conflict (wa_account_id, name) do update set
                    status = excluded.status, meta_id = coalesce(excluded.meta_id, wa_templates.meta_id),
                    reason = excluded.reason, checked_at = now(), updated_at = now()""")
                .params(acct.officeId(), acct.id(), k.name(), k.templateName, LANGUAGE, status == null ? TemplateStatus.PENDING.name() : status,
                        metaId, reason == null ? null : reason.length() > 500 ? reason.substring(0, 500) : reason)
                .update();
    }
}
