package sa.waslah.agent.billing;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.common.Stored;
import sa.waslah.agent.office.OfficeAlerts;

/** What happens to an invoice: made, paid, refunded, and what each does to the subscription. Runs under the office's tenant. */
@Service
public class BillingService {

    private static final Logger log = LoggerFactory.getLogger(BillingService.class);

    /** What a refund changed: the total refunded so far, whether it was all of it, and whether the period was taken back. */
    public record Refund(Invoice invoice, long refundedHalalas, boolean full, boolean periodTakenBack) {
    }

    private final JdbcClient jdbc;
    private final Invoices invoices;
    private final PayPages pages;
    private final PaymentGateways gateways;
    private final BillingProperties props;
    private final Subscription subscription;
    private final PlanLimits plans;
    private final OfficeAlerts alerts;
    private final PromoService promos;
    private final TransactionTemplate tx;
    private final BillingMail mail;
    private final Referrals referrals;

    public BillingService(JdbcClient jdbc, Invoices invoices, PayPages pages, PaymentGateways gateways,
                          BillingProperties props, Subscription subscription, PlanLimits plans, OfficeAlerts alerts,
                          PromoService promos, TransactionTemplate tx, BillingMail mail, Referrals referrals) {
        this.jdbc = jdbc;
        this.invoices = invoices;
        this.pages = pages;
        this.gateways = gateways;
        this.props = props;
        this.subscription = subscription;
        this.plans = plans;
        this.alerts = alerts;
        this.promos = promos;
        this.tx = tx;
        this.mail = mail;
        this.referrals = referrals;
    }

    /** Creates a subscription invoice and its hosted payment page. */
    public Invoice checkout(UUID officeId, PlanLimits.Plan plan, Cycle cycle) {
        // One checkout at a time per office (row lock): parallel requests cannot each take a discounted or free period.
        return tx.execute(status -> {
            promos.lockOffice();
            return checkoutLocked(officeId, plan, cycle);
        });
    }

    private Invoice checkoutLocked(UUID officeId, PlanLimits.Plan plan, Cycle cycle) {
        int activeMarketers = jdbc.sql("select count(*) from marketers where active").query(Integer.class).single();
        if (activeMarketers > plan.marketers) {
            throw ApiException.conflict("too_many_marketers",
                    "باقة " + plan.arabicName + " تسمح بـ " + plan.marketers + " مسوّقين. عطّل بعض المسوّقين أولاً.");
        }
        int numbers = jdbc.sql("select count(*) from wa_accounts where disconnected_at is null").query(Integer.class).single();
        if (numbers > plan.whatsappNumbers) {
            throw ApiException.conflict("too_many_numbers", "عندك " + numbers + " أرقام واتساب مربوطة، وباقة " + plan.arabicName
                    + (plan.whatsappNumbers == 1 ? " فيها رقم واحد" : " فيها " + plan.whatsappNumbers) + ". افصل الأرقام الزائدة أولا من صفحة ربط واتساب");
        }
        long gross = Money.halalas(plan.price(cycle));
        Optional<Promo.Applied> promo = promos.current();
        long discount = promo.map(a -> promos.discountHalalas(a, plan, cycle, gross)).orElse(0L);
        UUID promoId = discount > 0 ? promo.get().promo().id() : null;
        String promoCode = discount > 0 ? promo.get().promo().code() : null;

        // Reuse an unpaid invoice for the same choice (the same discount, the same gateway) instead of piling up new ones.
        // …and the same VAT: an invoice made before the VAT rate changed is not handed out again.
        long subtotalNow = gross - discount;
        long vatNow = Math.round(subtotalNow * props.vatPercent() / 100.0);
        Optional<Invoice> open = invoices.open(plan, cycle, discount, vatNow, gateways.forOffice(officeId).name());
        if (open.isPresent() && open.get().payUrl() != null) return open.get();

        String desc = "اشتراك حداء — باقة " + plan.arabicName + " (" + cycle.arabic + ")"
                + (discount > 0 ? " — خصم " + promoCode : "");
        long subtotal = gross - discount;
        Invoice inv = create(officeId, Invoice.Kind.SUBSCRIPTION, plan.name(), cycle, desc, null, null, subtotal, discount, promoId,
                promoCode, subtotal > 0);
        // One open subscription invoice at a time: older unpaid ones are voided (paying one anyway still counts).
        jdbc.sql("update invoices set status = 'VOID' where kind = 'SUBSCRIPTION' and status = 'DUE' and id <> ?")
                .param(inv.id()).update();
        if (subtotal == 0) {
            // A 100% discount: nothing to pay, the period starts now.
            markPaid(inv);
            return invoices.find(inv.id()).orElseThrow();
        }
        return inv;
    }

    /**
     * Free months from the Hidaa team: a zero invoice for the record, then the plan is active for that long
     * (from the later of now, the paid-until date and the trial end).
     */
    public Invoice comp(UUID officeId, PlanLimits.Plan plan, int months, String reason) {
        if (months < 1 || months > 24) throw ApiException.badRequest("bad_months", "عدد الأشهر من 1 إلى 24.");
        String desc = "أشهر مجانية من فريق حداء — باقة " + plan.arabicName + " (" + months + (months == 1 ? " شهر)" : " أشهر)")
                + (reason == null || reason.isBlank() ? "" : " — " + reason.trim());
        // The office keeps its billing cycle: free months on an annual subscription do not turn it monthly.
        Cycle cycle = subscription.state().cycle();
        Invoice inv = create(officeId, Invoice.Kind.COMP, plan.name(), cycle, desc, null, null, 0, 0, null, null, false);
        jdbc.sql("update invoices set status = 'PAID', paid_at = now() where id = ?").param(inv.id()).update();
        subscription.activateFor(plan, cycle, months, Instant.now());
        return invoices.find(inv.id()).orElseThrow();
    }

    /** Invoices paid without us hearing of it (a lost notification, a closed tab): asked about again before anything is stopped. */
    void confirmUnheard() {
        for (UUID id : invoices.unpaidWithPage()) {
            try {
                confirm(id);
            } catch (RuntimeException e) {
                log.warn("Invoice {} not checked with its provider: {}", id, e.getMessage());
            }
        }
    }

    /** Called after the customer returns from the payment page, or from the provider's notification. */
    public Invoice confirm(UUID invoiceId) {
        Invoice inv = invoices.require(invoiceId);
        if (inv.paid() || inv.providerRef() == null) return inv;
        if (!gateways.isPaid(inv.provider(), inv.providerRef())) return inv;
        // Paid and started together or not at all, one payment at a time: two at once would each add to the same old end date.
        boolean changed = Boolean.TRUE.equals(tx.execute(status -> {
            promos.lockOffice();
            return markPaid(inv);
        }));
        if (changed) mail.paid(invoices.find(invoiceId).orElseThrow());
        if (changed && inv.kind() == Invoice.Kind.OVERAGE) subscription.settled();
        return invoices.find(invoiceId).orElseThrow();
    }

    /**
     * The Hidaa team recorded a payment made outside the payment page (e.g. a bank transfer): the invoice is paid and
     * applied as if paid online. Returns false if it was already paid.
     */
    public boolean markPaidByOperator(UUID invoiceId) {
        return markPaidByOperator(invoiceId, null);
    }

    /** @param reference the transfer reference the team recorded, shown on the receipt */
    public boolean markPaidByOperator(UUID invoiceId, String reference) {
        Invoice inv = invoices.require(invoiceId);
        if (inv.paid()) return false;
        String ref = reference == null || reference.isBlank() ? null : reference.trim().substring(0, Math.min(100, reference.trim().length()));
        boolean changed = tx.execute(status -> {
            promos.lockOffice();
            boolean c = markPaid(inv);
            if (c) {
                jdbc.sql("update invoices set provider = coalesce(provider, 'MANUAL'), paid_method = 'MANUAL', paid_reference = ? where id = ?")
                        .params(ref, inv.id()).update();
            }
            return c;
        });
        if (changed) mail.paid(invoices.find(invoiceId).orElseThrow());
        if (changed && inv.kind() == Invoice.Kind.OVERAGE) subscription.settled();
        return changed;
    }

    /** Marks a DUE (or voided, if the provider took the money anyway) invoice paid, once, and applies it. */
    private boolean markPaid(Invoice inv) {
        int changed = jdbc.sql("update invoices set status = 'PAID', paid_at = now() where id = ? and status in ('DUE', 'VOID')")
                .param(inv.id()).update();
        if (changed == 1 && inv.kind() == Invoice.Kind.SUBSCRIPTION) {
            subscription.activate(PlanLimits.Plan.valueOf(inv.plan()), inv.cycle(), Instant.now());
            UUID promoId = jdbc.sql("select promo_code_id from invoices where id = ?").param(inv.id())
                    .query((rs, n) -> rs.getObject(1, UUID.class)).optional().orElse(null);
            promos.onPaid(promoId);
        }
        // The office's marketer earns their share (not on test payments: the ledger checks the invoice).
        if (changed == 1) referrals.onPaid(inv.id());
        return changed == 1;
    }

    /** Overage for a finished month: replies over the allowance times the plan's per-reply price. Idempotent. */
    public Optional<Invoice> overage(UUID officeId, LocalDate monthStart) {
        LocalDate next = monthStart.plusMonths(1);
        PlanLimits.Usage u = plans.usageBetween(monthStart, next);
        if (u.overage() <= 0) return Optional.empty();
        boolean exists = jdbc.sql("select exists(select 1 from invoices where kind = 'OVERAGE' and period_start = ?)")
                .param(Date.valueOf(monthStart)).query(Boolean.class).single();
        if (exists) return Optional.empty();
        String desc = "محادثات إضافية لشهر " + monthStart.toString().substring(0, 7) + ": " + u.overage() + " محادثة × "
                + u.plan().overagePerConversationSar.stripTrailingZeros().toPlainString() + " ريال";
        Invoice inv = create(officeId, Invoice.Kind.OVERAGE, u.plan().name(), null, desc, monthStart, next.minusDays(1),
                Money.halalas(u.overageSar()), 0, null, null, true);
        alerts.raise(officeId, "INVOICE_DUE", inv.id(), "فاتورة المحادثات الإضافية لشهر " + monthStart.toString().substring(0, 7)
                + " جاهزة: " + Money.plain(inv.totalHalalas()) + " ريال" + (inv.vatHalalas() > 0 ? " شامل الضريبة." : "."), "invoice-" + inv.id());
        mail.due(inv);
        return Optional.of(inv);
    }

    /** Development only: pays a mock invoice. */
    public Invoice mockPay(UUID invoiceId) {
        if (!(gateways.main() instanceof MockPaymentGateway mock)) {
            throw ApiException.notFound("not_found", "غير متاح.");
        }
        Invoice inv = invoices.require(invoiceId);
        mock.pay(inv.providerRef());
        return confirm(invoiceId);
    }

    private Invoice create(UUID officeId, Invoice.Kind kind, String plan, Cycle cycle, String description, LocalDate from,
                           LocalDate to, long subtotal, long discount, UUID promoId, String promoCode, boolean withPayPage) {
        long vat = Math.round(subtotal * props.vatPercent() / 100.0);
        UUID id = UUID.randomUUID();
        String number = "W" + Riyadh.today().toString().replace("-", "").substring(2) + "-"
                + id.toString().substring(0, 6).toUpperCase();
        jdbc.sql("""
                insert into invoices (id, office_id, number, kind, plan, cycle, description, period_start, period_end,
                                      subtotal_halalas, vat_halalas, total_halalas, discount_halalas, promo_code_id, promo_code)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(id, officeId, number, kind.name(), plan, Stored.name(cycle), description,
                        from == null ? null : Date.valueOf(from), to == null ? null : Date.valueOf(to),
                        subtotal, vat, subtotal + vat, discount, promoId, promoCode)
                .update();
        if (withPayPage) {
            try {
                pages.attach(officeId, id, number, subtotal + vat, description);
            } catch (RuntimeException e) {
                log.warn("Payment page for invoice {} not created: {}", id, e.getMessage());
                if (kind == Invoice.Kind.SUBSCRIPTION) {
                    throw PayPages.unavailable();
                }
            }
        }
        return invoices.find(id).orElseThrow();
    }

    /**
     * «ادفع» on a due invoice: its payment page, or a new one when that page expired or is about to (Moyasar pages last
     * 7 days, and an overage invoice can wait longer than that). Paid in the meantime: returned as paid.
     */
    public Invoice payPage(UUID invoiceId) {
        Invoice inv = confirm(invoiceId);
        if (!inv.payable()) return inv;
        if (pages.stillGood(invoiceId)) return inv;
        UUID officeId = invoices.officeOf(invoiceId);
        try {
            pages.attach(officeId, invoiceId, inv.number(), inv.totalHalalas(), inv.description());
        } catch (RuntimeException e) {
            log.warn("New payment page for invoice {} not created: {}", invoiceId, e.getMessage());
            throw PayPages.unavailable();
        }
        return invoices.find(invoiceId).orElseThrow();
    }

    /**
     * The provider reports {@code refundedHalalas} refunded on the invoice's payment so far (a total, so a repeated
     * notification changes nothing). All of it: the invoice is REFUNDED, and a subscription's period is taken back
     * (paid-until moves back by the months it bought; the usual renewal and grace follow). Part of it (a correction):
     * recorded, the subscription stays. Empty when nothing changed.
     */
    public Optional<Refund> refunded(UUID invoiceId, long refundedHalalas) {
        return tx.execute(status -> {
            promos.lockOffice();
            Invoice inv = invoices.find(invoiceId).orElse(null);
            if (inv == null || inv.totalHalalas() <= 0) return Optional.<Refund>empty();
            if (!inv.status().collected()) return Optional.<Refund>empty();
            long amount = Math.min(refundedHalalas, inv.totalHalalas());
            if (amount <= inv.refundedHalalas()) return Optional.<Refund>empty();
            jdbc.sql("update invoices set refunded_halalas = ?, refunded_at = now() where id = ?").params(amount, invoiceId).update();
            boolean full = amount >= inv.totalHalalas();
            boolean takenBack = false;
            if (full && jdbc.sql("update invoices set status = 'REFUNDED' where id = ? and status = 'PAID'").param(invoiceId).update() == 1
                    && inv.kind() == Invoice.Kind.SUBSCRIPTION) {
                subscription.takeBack(inv.cycle().months);
                takenBack = true;
            }
            referrals.onRefund(invoiceId);
            return Optional.of(new Refund(invoices.find(invoiceId).orElseThrow(), amount, full, takenBack));
        });
    }
}
