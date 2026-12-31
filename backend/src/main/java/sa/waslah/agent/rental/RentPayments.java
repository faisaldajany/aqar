package sa.waslah.agent.rental;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.text.Words;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * دفعات الإيجار: the tenant is reminded of each payment, the office marks what arrived, and the owner hears of it. Hidaa takes no
 * money and names no account: it is paid the way the contract says. «دفعت» from the tenant is a claim until the office confirms.
 */
@Service
public class RentPayments implements IncomingText {

    static final int BEFORE_DAYS = 5, LATE_DAYS = 3;
    private static final Set<Integer> A_YEAR = Set.of(1, 2, 4, 12);
    private static final Pattern CLAIMS = Pattern.compile("(تم |انا |والله )?(دفعت|دفعتها|حولت|حولتها|سددت|سددتها|الدفع|الدفعة|التحويل|السداد)( (المبلغ|الايجار|الدفعة|امس|اليوم))*[\\s.!]*");

    record PerYear(Integer perYear) {
    }

    private record Payment(UUID id, String title, String tenant, String tenantPhone, String owner, String ownerPhone, BigDecimal amount, LocalDate due) {
        List<String> toTenant() {
            return List.of(tenant, title, Money.riyals(amount), Rentals.DAY.format(due));
        }
    }

    private static final String LIVE = """
            select p.id, r.title, r.tenant_name, r.tenant_phone, coalesce(nullif(trim(r.owner_name), ''), 'مالكنا العزيز'), r.owner_phone, p.amount, p.due_on
            from rent_payments p join rentals r on r.id = p.rental_id
            where r.ended_at is null and p.paid_at is null
            """;

    private final JdbcClient jdbc;
    private final WhatsAppSender sender;
    private final OfficeAlerts alerts;
    private final PlanLimits plans;

    RentPayments(JdbcClient jdbc, WhatsAppSender sender, OfficeAlerts alerts, PlanLimits plans) {
        this.jdbc = jdbc;
        this.sender = sender;
        this.alerts = alerts;
        this.plans = plans;
    }

    // ---- The schedule ----

    /** How many payments a year this contract has; null stops following them. What was paid stays. */
    List<Map<String, Object>> plan(UUID rental, Integer perYear, LocalDate today) {
        if (perYear != null) {
            plans.require(PlanLimits.Feature.RENT_PAYMENTS);
            if (!A_YEAR.contains(perYear)) throw ApiException.badRequest("bad_payments", "الدفعات بالسنة 1 أو 2 أو 4 أو 12");
            boolean priced = jdbc.sql("select annual_rent is not null and annual_rent > 0 from rentals where id = ? and ended_at is null").param(rental).query(Boolean.class).optional()
                    .orElseThrow(() -> ApiException.notFound("no_rental", "العقد غير موجود"));
            if (!priced) throw ApiException.badRequest("no_rent", "اكتب الإيجار السنوي في العقد أولا");
        }
        jdbc.sql("update rentals set payments_per_year = ?::int where id = ? and ended_at is null").params(perYear, rental).update();
        reschedule(rental, today);
        return list();
    }

    /** The unpaid ones from today on, made again: after the rent, the end or the number of payments changed. */
    void reschedule(UUID rental, LocalDate today) {
        jdbc.sql("delete from rent_payments where rental_id = ? and paid_at is null and claimed_at is null and due_on >= ?").params(rental, Date.valueOf(today)).update();
        extend(rental, today);
    }

    /** Adds the payments of the contract's year that are not there yet. */
    void extend(UUID rental, LocalDate today) {
        record Contract(LocalDate ends, BigDecimal rent, int perYear) {
        }
        Contract c = jdbc.sql("select ends_on, annual_rent, payments_per_year from rentals where id = ? and ended_at is null and payments_per_year is not null and annual_rent > 0").param(rental)
                .query((rs, n) -> new Contract(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2), rs.getInt(3))).optional().orElse(null);
        if (c == null) return;
        List<LocalDate> days = days(c.ends(), c.perYear());
        BigDecimal each = c.rent().divide(BigDecimal.valueOf(c.perYear()), 2, RoundingMode.DOWN);
        for (int i = 0; i < days.size(); i++) {
            if (days.get(i).isBefore(today)) continue;
            // The last carries what does not divide.
            BigDecimal amount = i < days.size() - 1 ? each : c.rent().subtract(each.multiply(BigDecimal.valueOf(days.size() - 1L)));
            jdbc.sql("insert into rent_payments (office_id, rental_id, due_on, amount) values (?, ?, ?, ?) on conflict (rental_id, due_on) do nothing")
                    .params(TenantContext.require(), rental, Date.valueOf(days.get(i)), amount).update();
        }
    }

    /** The first is on the day the contract's year begins. */
    static List<LocalDate> days(LocalDate ends, int perYear) {
        LocalDate starts = ends.minusYears(1).plusDays(1);
        List<LocalDate> out = new ArrayList<>();
        for (int i = 0; i < perYear; i++) out.add(starts.plusMonths((long) i * 12 / perYear));
        return out;
    }

    // ---- Reminders ----

    /** Runs as the office, by day. Returns how many tenants were reminded. */
    int remind(LocalDate today) {
        if (!plans.has(PlanLimits.Feature.RENT_PAYMENTS)) return 0;
        for (Payment p : payments(LIVE + " and p.warned_at is null and p.due_on < ? and p.due_on > ? order by p.due_on limit 50", today.minusDays(LATE_DAYS - 1L), today.minusDays(60))) {
            jdbc.sql("update rent_payments set warned_at = now() where id = ?").param(p.id()).update();
            alerts.raise(TenantContext.require(), "RENT_LATE", p.id(), "تأخرت دفعة إيجار «" + p.title() + "» على " + p.tenant() + "، " + Money.riyals(p.amount()) + " من " + Rentals.DAY.format(p.due()), "rent-late-" + p.id());
        }
        List<Payment> due = payments(LIVE + " and p.reminded_at is null and p.claimed_at is null and p.due_on >= ? and p.due_on <= ? order by p.due_on limit 50", today, today.plusDays(BEFORE_DAYS));
        if (due.isEmpty() || !sender.ready(WaTemplates.Kind.RENT_DUE)) return 0;
        int sent = 0;
        for (Payment p : due) if (send(p)) sent++;
        return sent;
    }

    private boolean send(Payment p) {
        jdbc.sql("update rent_payments set reminded_at = now() where id = ?").param(p.id()).update();
        return sender.toPhone(p.tenantPhone(), WaTemplates.Kind.RENT_DUE, p.toTenant()).ok();
    }

    /** The office reminds them again, at most once a day. */
    void remindAgain(UUID id) {
        plans.require(PlanLimits.Feature.RENT_PAYMENTS);
        Payment p = one(id);
        if (jdbc.sql("select reminded_at > now() - interval '20 hours' from rent_payments where id = ? and reminded_at is not null").param(id).query(Boolean.class).optional().orElse(false)) {
            throw ApiException.conflict("reminded", "ذكرناه اليوم. جرب بكرة");
        }
        if (!sender.ready(WaTemplates.Kind.RENT_DUE)) throw ApiException.conflict("not_ready", "قالب «" + WaTemplates.Kind.RENT_DUE.label + "» لم تعتمده Meta بعد");
        if (!send(p)) throw ApiException.conflict("not_sent", "ما وصل التذكير. تأكد من رقم المستأجر");
    }

    // ---- What arrived ----

    /** «دفعت»: noted for the one they were reminded of, for the office to check. */
    @Override
    public void received(Text t) {
        String said = t.body() == null ? "" : Words.plain(t.body()).replaceAll("[أإآ]", "ا").trim();
        if (!CLAIMS.matcher(said).matches()) return;
        payments(LIVE + " and r.tenant_phone = ? and p.reminded_at > now() - interval '30 days' and p.claimed_at is null order by p.due_on limit 1", t.from()).forEach(p -> {
            jdbc.sql("update rent_payments set claimed_at = now(), claim_message_id = ? where id = ?").params(t.message(), p.id()).update();
            alerts.raise(t.office(), "RENT_CLAIMED", p.id(), p.tenant() + " يقول دفع إيجار «" + p.title() + "»، " + Money.riyals(p.amount()) + ". تأكد وسجل وصوله", "rent-claimed-" + p.id());
        });
    }

    /** Whether this message said a payment was made. */
    public boolean claimed(UUID message) {
        return jdbc.sql("select exists(select 1 from rent_payments where claim_message_id = ?)").param(message).query(Boolean.class).single();
    }

    /** The office has it; the owner is told. Returns whether they were, or null when there is no owner to tell. */
    Boolean paid(UUID id) {
        Payment p = one(id);
        if (jdbc.sql("update rent_payments set paid_at = now() where id = ? and paid_at is null").param(id).update() == 0) throw none();
        return p.ownerPhone() == null ? null
                : sender.toPhone(p.ownerPhone(), WaTemplates.Kind.RENT_PAID, List.of(p.owner(), p.title(), Money.riyals(p.amount()), Rentals.DAY.format(p.due()))).ok();
    }

    List<Map<String, Object>> list() {
        return jdbc.sql("""
                        select p.id, p.rental_id, r.title, r.tenant_name, p.due_on, p.amount, p.reminded_at, p.claimed_at, p.paid_at
                        from rent_payments p join rentals r on r.id = p.rental_id
                        where r.ended_at is null and (p.paid_at is null or p.paid_at > now() - interval '30 days')
                        order by (p.paid_at is not null), p.due_on limit 500""")
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject(1, UUID.class));
                    m.put("rentalId", rs.getObject(2, UUID.class));
                    m.put("title", rs.getString(3));
                    m.put("tenant", rs.getString(4));
                    m.put("dueOn", rs.getDate(5).toLocalDate().toString());
                    m.put("amount", rs.getBigDecimal(6));
                    m.put("reminded", rs.getTimestamp(7) != null);
                    m.put("claimed", rs.getTimestamp(8) != null);
                    m.put("paid", rs.getTimestamp(9) != null);
                    return m;
                }).list();
    }

    private Payment one(UUID id) {
        return payments(LIVE + " and p.id = ?", id).stream().findFirst().orElseThrow(RentPayments::none);
    }

    private List<Payment> payments(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query((rs, n) -> new Payment(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getBigDecimal(7), rs.getDate(8).toLocalDate())).list();
    }

    private static ApiException none() {
        return ApiException.notFound("no_payment", "الدفعة غير موجودة أو مسجلة من قبل");
    }
}
