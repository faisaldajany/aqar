package sa.waslah.agent.customers;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.listing.ListingStatus;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.office.Offices;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * العربون: what was agreed, sent to the customer in writing, and the property off the market once it is paid. The money goes from
 * the customer to the owner or the office; Hidaa never takes it and never asks for a card or an account. The brokerage law
 * limits it to 5% of the deal, and so does the database.
 */
@Service
public class Deposits {

    /** Who takes the money. */
    enum Holder { OWNER, OFFICE }

    record Ask(UUID conversationId, UUID listingId, BigDecimal amount, Holder holder, LocalDate dueOn) {
    }

    /** Where one is; the last three are ends. */
    enum Status { ASKED, PAID, DONE, RETURNED, CANCELLED }

    /** How one ends. */
    enum End { DONE, RETURNED, CANCELLED }

    private record Row(UUID conversation, UUID listing, String title, BigDecimal amount, LocalDate due, boolean hid, Status was) {
    }

    static final BigDecimal MOST = new BigDecimal("0.05");

    private final Offices offices;
    private final JdbcClient jdbc;
    private final ListingStore listings;
    private final WhatsAppSender sender;
    private final OfficeAlerts alerts;
    private final PlanLimits plans;
    private final TransactionTemplate tx;

    public Deposits(Offices offices, JdbcClient jdbc, ListingStore listings, WhatsAppSender sender, OfficeAlerts alerts, PlanLimits plans, TransactionTemplate tx) {
        this.offices = offices;
        this.jdbc = jdbc;
        this.listings = listings;
        this.sender = sender;
        this.alerts = alerts;
        this.plans = plans;
        this.tx = tx;
    }

    List<Map<String, Object>> list() {
        return jdbc.sql("""
                        select d.id, d.conversation_id, coalesce(nullif(trim(l.customer_name), ''), nullif(trim(k.profile_name), '')), d.listing_id, p.title || ' في ' || p.district,
                               d.amount, d.holder, d.due_on, d.status, d.created_at
                        from deposits d join listings p on p.id = d.listing_id
                        join conversations c on c.id = d.conversation_id join contacts k on k.id = c.contact_id
                        left join leads l on l.conversation_id = d.conversation_id
                        where d.status in ('ASKED', 'PAID') or d.closed_at > now() - interval '90 days'
                        order by (d.status in ('ASKED', 'PAID')) desc, d.created_at desc limit 200""")
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject(1, UUID.class));
                    m.put("conversationId", rs.getObject(2, UUID.class));
                    m.put("customer", rs.getString(3));
                    m.put("listingId", rs.getObject(4, UUID.class));
                    m.put("listing", rs.getString(5));
                    m.put("amount", rs.getBigDecimal(6));
                    m.put("holder", rs.getString(7));
                    m.put("dueOn", rs.getDate(8).toLocalDate().toString());
                    m.put("status", rs.getString(9));
                    m.put("createdAt", rs.getTimestamp(10).toInstant().toString());
                    return m;
                }).list();
    }

    /** Writes it down and sends the customer what was agreed. Returns whether it reached them. */
    boolean ask(Ask a) {
        plans.require(PlanLimits.Feature.DEPOSITS);
        if (a.conversationId() == null || a.listingId() == null) throw ApiException.badRequest("missing", "اختر العميل والعقار");
        ListingStore.Listing l = listings.find(a.listingId()).filter(ListingStore.Listing::available)
                .orElseThrow(() -> ApiException.conflict("not_active", "العربون لعقار معروض وترخيصه ساري"));
        if (a.holder() == null) throw ApiException.badRequest("bad_holder", "حدد من يستلم العربون");
        BigDecimal most = l.price().multiply(MOST);
        if (a.amount() == null || a.amount().signum() <= 0) throw ApiException.badRequest("bad_amount", "اكتب مبلغ العربون بالريال");
        if (a.amount().compareTo(most) > 0) throw ApiException.badRequest("over_limit", "نظام الوساطة يحدد العربون بـ5% من قيمة الصفقة، وهي هنا " + Money.riyals(most.setScale(0, RoundingMode.DOWN)));
        if (a.dueOn() == null || a.dueOn().isBefore(Riyadh.today()) || a.dueOn().isAfter(Riyadh.today().plusDays(90))) {
            throw ApiException.badRequest("bad_date", "آخر موعد للعربون من اليوم وحتى 90 يوم");
        }
        if (!jdbc.sql("select exists(select 1 from conversations where id = ?)").param(a.conversationId()).query(Boolean.class).single()) {
            throw ApiException.notFound("no_customer", "العميل غير موجود");
        }
        try {
            jdbc.sql("insert into deposits (office_id, listing_id, conversation_id, amount, price, holder, due_on) values (?, ?, ?, ?, ?, ?, ?)")
                    .params(TenantContext.require(), l.id(), a.conversationId(), a.amount(), l.price(), a.holder().name(), Date.valueOf(a.dueOn())).update();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("has_deposit", "على هذا العقار عربون قائم");
        }
        return tell(a.conversationId(), "العربون المتفق عليه لـ" + l.title() + " في " + l.district() + ": " + Money.riyals(a.amount()) + "، ويستلمه " + (a.holder() == Holder.OWNER ? "المالك" : "المكتب")
                + ". آخر موعد " + a.dueOn() + ". يرسل لك المكتب طريقة الدفع، واسأله متى يرجع لك العربون قبل ما تدفع");
    }

    /** It arrived: nobody else is offered the property. */
    boolean paid(UUID id) {
        Row r = tx.execute(s -> {
            Row was = live(id);
            if (was.was() != Status.ASKED) throw ApiException.conflict("already", "العربون مسجل من قبل");
            boolean hide = listings.find(was.listing()).filter(ListingStore.Listing::active).isPresent();
            if (hide) listings.setStatus(was.listing(), ListingStatus.HIDDEN);
            jdbc.sql("update deposits set status = 'PAID', paid_at = now(), hid_listing = ? where id = ?").params(hide, id).update();
            return was;
        });
        return tell(r.conversation(), "وصل عربونك لـ" + r.title() + ": " + Money.riyals(r.amount()) + "، والعقار محجوز لك. المكتب يكمل معك الخطوة الجاية");
    }

    /** Done: the deal went through. Returned or called off: the property is offered again, if it was this that hid it. */
    void close(UUID id, End end) {
        tx.executeWithoutResult(s -> {
            Row r = live(id);
            boolean paid = r.was() == Status.PAID;
            if (end == End.CANCELLED ? paid : !paid) throw ApiException.conflict("wrong_step", paid ? "العربون مدفوع. سجل رجوعه للعميل أو تمام الصفقة" : "العربون ما وصل بعد");
            jdbc.sql("update deposits set status = ?, closed_at = now() where id = ?").params(end.name(), id).update();
            boolean stillHidden = r.hid() && listings.find(r.listing()).filter(l -> l.status() == ListingStatus.HIDDEN).isPresent();
            if (stillHidden) listings.setStatus(r.listing(), end == End.DONE ? ListingStatus.SOLD : ListingStatus.ACTIVE);
        });
    }

    /** Locked, so two people pressing at once do one thing. */
    private Row live(UUID id) {
        return jdbc.sql("""
                        select d.conversation_id, d.listing_id, p.title || ' في ' || p.district, d.amount, d.due_on, d.hid_listing, d.status
                        from deposits d join listings p on p.id = d.listing_id where d.id = ? and d.status in ('ASKED', 'PAID') for update of d""").param(id)
                .query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getDate(5).toLocalDate(), rs.getBoolean(6), Status.valueOf(rs.getString(7))))
                .optional().orElseThrow(() -> ApiException.notFound("no_deposit", "العربون غير موجود أو انتهى"));
    }

    private boolean tell(UUID conversation, String text) {
        return sender.toCustomer(conversation, new WhatsAppSender.Message(text, null, List.of(), text)).ok();
    }

    /** Cloud Scheduler: the daily-report job. */
    @Scheduled(cron = "0 25 * * * *", zone = Riyadh.ID)
    public void hourly() {
        int hour = Riyadh.now().getHour();
        if (hour >= 9 && hour < 21) offices.each("Deposits past their day", office -> warn(Riyadh.today()));
    }

    int warn(LocalDate today) {
        List<UUID> late = jdbc.sql("""
                        update deposits set warned_at = now() where status = 'ASKED' and due_on < ? and warned_at is null returning id""").param(Date.valueOf(today)).query(UUID.class).list();
        for (UUID id : late) {
            jdbc.sql("select p.title || ' في ' || p.district from deposits d join listings p on p.id = d.listing_id where d.id = ?").param(id).query(String.class).optional()
                    .ifPresent(title -> alerts.raise(TenantContext.require(), "DEPOSIT_LATE", id, "عدى موعد العربون على «" + title + "» وما سجلت وصوله", "deposit-late-" + id));
        }
        return late.size();
    }
}
