package sa.waslah.agent.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.common.SaudiNumbers;
import sa.waslah.agent.listing.MarketerStore;
import sa.waslah.agent.office.FalStatus;
import sa.waslah.agent.report.DailyReport;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.WebhookProcessor;

/** Trial, checkout, payment confirmation, renewal and overage, and the daily report, on a real database. */
class BillingFlowTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired MarketerStore marketers;
    @Autowired BillingService billing;
    @Autowired Invoices invoices;
    @Autowired Receipts receipts;
    @Autowired BillingJobs jobs;
    @Autowired Subscription subscription;
    @Autowired PaymentGateway gateway;
    @Autowired DailyReport reports;
    @Autowired JdbcClient jdbc;
    @Autowired TestRestTemplate rest;

    UUID office;
    String phoneNumberId;

    @BeforeEach
    void setUp() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "1100012345", "مالك", tag + "@bill.sa", "password123")).officeId();
        phoneNumberId = "PN-" + tag;
        TenantContext.run(office, () -> signup.complete(new EmbeddedSignupService.Request(null, null, phoneNumberId, true)));
        String body = """
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "contacts":[{"profile":{"name":"عميل"},"wa_id":"966557778888"}],
                "messages":[{"from":"966557778888","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"السلام"}}]}}]}]}"""
                .formatted(phoneNumberId, tag, Instant.now().getEpochSecond());
        processor.process(body.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aPaymentWeNeverHeardOfIsFoundBeforeTheAgentStops() {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.BASIC, Cycle.MONTHLY));
        ((MockPaymentGateway) gateway).pay(inv.providerRef()); // no notification, and they closed the tab
        TenantContext.run(office, () -> {
            jdbc.sql("update offices set trial_ends_at = now() - interval '1 hour'").update();
            jobs.runFor(office, Instant.now());
        });
        assertThat(TenantContext.call(office, () -> subscription.state()).status()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(TenantContext.call(office, () -> invoices.find(inv.id()).orElseThrow()).paid()).isTrue();
    }

    @Test
    void twoPaymentsAtOnceBothCount() throws Exception {
        Invoice month = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.BASIC, Cycle.MONTHLY));
        Invoice year = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.BASIC, Cycle.ANNUAL));
        Instant trialEnd = TenantContext.call(office, () -> subscription.state()).trialEndsAt();
        ((MockPaymentGateway) gateway).pay(month.providerRef());
        ((MockPaymentGateway) gateway).pay(year.providerRef());
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            List<Future<?>> all = new ArrayList<>();
            for (Invoice i : List.of(month, year, month, year)) all.add(pool.submit(() -> TenantContext.run(office, () -> billing.confirm(i.id()))));
            for (Future<?> f : all) f.get(30, TimeUnit.SECONDS);
        }
        assertThat(Duration.between(trialEnd, TenantContext.call(office, () -> subscription.state()).paidUntil()).toDays()).as("13 months, once each").isBetween(394L, 398L);
    }

    @Test
    void theReportCatchesUpWhenItsHourWasMissed() {
        TenantContext.run(office, () -> jdbc.sql("update offices set report_enabled = true, report_hour = 9").update());
        assertThat(TenantContext.call(office, () -> List.of(reports.due(8, Riyadh.today()), reports.due(9, Riyadh.today()), reports.due(11, Riyadh.today()), reports.due(12, Riyadh.today()))))
                .containsExactly(false, true, true, false);
    }

    @Test
    void daysAreRiyadhDays() {
        assertThat(jdbc.sql("select current_setting('TimeZone')").query(String.class).single()).isEqualTo("Asia/Riyadh");
    }

    @Test
    void newOfficeIsOnA14DayTrial() {
        Subscription.State s = TenantContext.call(office, () -> subscription.state());
        assertThat(s.status()).isEqualTo(SubscriptionStatus.TRIAL);
        assertThat(s.serving(Instant.now())).isTrue();
        assertThat(s.trialDaysLeft(Instant.now())).isEqualTo(14);
        assertThat(s.falStatus()).isEqualTo(FalStatus.PENDING_REVIEW);
    }

    @Test
    void checkoutThenPayActivatesAfterTheTrial() {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.BASIC, Cycle.MONTHLY));
        assertThat(inv.subtotalHalalas()).isEqualTo(49_900);
        assertThat(inv.vatHalalas()).isEqualTo(7_485);
        assertThat(inv.totalHalalas()).isEqualTo(57_385);
        assertThat(inv.payUrl()).contains("/billing/pay?invoice=" + inv.id());
        assertThat(TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.BASIC, Cycle.MONTHLY)).id())
                .as("unpaid invoice reused").isEqualTo(inv.id());

        assertThat(TenantContext.call(office, () -> billing.confirm(inv.id())).status()).as("not paid yet").isEqualTo(Invoice.Status.DUE);
        assertThat(TenantContext.call(office, () -> billing.mockPay(inv.id())).status()).isEqualTo(Invoice.Status.PAID);

        Subscription.State s = TenantContext.call(office, () -> subscription.state());
        assertThat(s.status()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(Duration.between(s.trialEndsAt(), s.paidUntil()).toDays()).isBetween(27L, 31L);
    }

    @Test
    void downgradeIsRefusedWithTooManyMarketers() {
        TenantContext.run(office, () -> {
            for (int i = 0; i < 3; i++) marketers.insert(office, "م" + i, "96655000000" + i, List.of("الملقا"));
        });
        assertThatThrownBy(() -> TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.BASIC, Cycle.MONTHLY)))
                .isInstanceOf(ApiException.class).hasMessageContaining("مسوقين");
        assertThat(TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.ANNUAL)).subtotalHalalas())
                .isEqualTo(999_000);
    }

    @Test
    void moyasarNotificationIsVerifiedWithTheProvider() {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY));
        // A notification alone does nothing: the provider still says unpaid.
        rest.postForEntity("/webhooks/moyasar", Map.of("id", inv.providerRef(), "status", "paid"), Map.class);
        assertThat(TenantContext.call(office, () -> invoices.find(inv.id()).orElseThrow().status())).isEqualTo(Invoice.Status.DUE);

        ((MockPaymentGateway) gateway).pay(inv.providerRef());
        rest.postForEntity("/webhooks/moyasar", Map.of("id", inv.providerRef()), Map.class);
        assertThat(TenantContext.call(office, () -> invoices.find(inv.id()).orElseThrow().status())).isEqualTo(Invoice.Status.PAID);
        assertThat(TenantContext.call(office, () -> subscription.state().plan())).isEqualTo(PlanLimits.Plan.GROWTH);
    }

    @Test
    void dashboardWebhookFindsTheInvoiceInsideThePayment() {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY));
        ((MockPaymentGateway) gateway).pay(inv.providerRef());
        // Shape of Moyasar's dashboard webhook: the event's own id, and the payment (with its invoice) in "data".
        var res = rest.postForEntity("/webhooks/moyasar", Map.of("id", "evt_" + inv.providerRef(), "type", "payment_paid",
                "live", false, "data", Map.of("id", "pay_123", "status", "paid", "invoice_id", inv.providerRef())), Map.class);
        assertThat(res.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(TenantContext.call(office, () -> invoices.find(inv.id()).orElseThrow().status())).isEqualTo(Invoice.Status.PAID);
    }

    @Test
    void trialEndsThenAgentStops() {
        TenantContext.run(office, () -> jdbc.sql("update offices set trial_ends_at = now() + interval '2 days'").update());
        TenantContext.run(office, () -> jobs.runFor(office, Instant.now()));
        assertThat(kinds()).contains("TRIAL_ENDING");

        TenantContext.run(office, () -> jobs.runFor(office, Instant.now().plus(3, ChronoUnit.DAYS)));
        Subscription.State s = TenantContext.call(office, () -> subscription.state());
        assertThat(s.status()).isEqualTo(SubscriptionStatus.EXPIRED);
        assertThat(s.serving(Instant.now())).isFalse();
        assertThat(kinds()).contains("TRIAL_ENDED");
    }

    @Test
    void lapsedRenewalGetsGraceThenStops() {
        TenantContext.run(office, () -> jdbc.sql("""
                update offices set subscription_status = 'ACTIVE', paid_until = now() - interval '1 hour'""").update());
        TenantContext.run(office, () -> jobs.runFor(office, Instant.now()));
        assertThat(TenantContext.call(office, () -> subscription.state().status())).isEqualTo(SubscriptionStatus.PAST_DUE);
        assertThat(TenantContext.call(office, () -> invoices.list())).extracting(Invoice::kind).contains(Invoice.Kind.SUBSCRIPTION);
        assertThat(TenantContext.call(office, () -> subscription.state().serving(Instant.now()))).isTrue();

        TenantContext.run(office, () -> jobs.runFor(office, Instant.now().plus(8, ChronoUnit.DAYS)));
        assertThat(TenantContext.call(office, () -> subscription.state().status())).isEqualTo(SubscriptionStatus.EXPIRED);
    }

    @Test
    void overageIsInvoicedOncePerMonth() {
        LocalDate lastMonth = Riyadh.today().withDayOfMonth(1).minusMonths(1);
        Instant mid = lastMonth.plusDays(14).atTime(12, 0).atZone(Riyadh.ZONE).toInstant();
        TenantContext.run(office, () -> {
            jdbc.sql("update offices set subscription_status = 'ACTIVE'").update();
            UUID conv = jdbc.sql("select id from conversations").query(UUID.class).single();
            jdbc.sql("""
                    insert into agent_sessions (office_id, conversation_id, started_at)
                    select ?, ?, ? from generate_series(1, 505)""")
                    .params(office, conv, Timestamp.from(mid)).update();
        });
        Invoice inv = TenantContext.call(office, () -> billing.overage(office, lastMonth)).orElseThrow();
        assertThat(inv.subtotalHalalas()).isEqualTo(250);   // 5 conversations × 0.50 SAR
        assertThat(inv.totalHalalas()).isEqualTo(288);
        assertThat(TenantContext.call(office, () -> billing.overage(office, lastMonth))).isEmpty();
        assertThat(kinds()).contains("INVOICE_DUE");
    }

    @Test
    void dailyReportIsKeptEvenWithoutATemplate() {
        TenantContext.run(office, () -> jdbc.sql("update offices set owner_phone = '966551234567'").update());
        DailyReport.Report r = TenantContext.call(office, () -> reports.send(office, Riyadh.today()));
        assertThat(r.numbers().get("inquiries")).isEqualTo(1);
        assertThat(r.text()).contains("استفسارات جديدة: 1");
        String error = TenantContext.call(office, () -> jdbc.sql("select error from daily_reports").query(String.class).single());
        assertThat(error).isEqualTo("no approved report template");
    }

    @Test
    void phoneAndFalFormats() {
        assertThat(SaudiNumbers.mobile("055 123 4567")).isEqualTo("966551234567");
        assertThat(SaudiNumbers.mobile("+966 55 123 4567")).isEqualTo("966551234567");
        assertThat(SaudiNumbers.mobile("٠٥٥١٢٣٤٥٦٧")).isEqualTo("966551234567");
        assertThatThrownBy(() -> SaudiNumbers.mobile("0112345678")).isInstanceOf(ApiException.class);
        assertThat(SaudiNumbers.fal("1100-012345")).isEqualTo("1100012345");
        assertThatThrownBy(() -> SaudiNumbers.fal("123")).isInstanceOf(ApiException.class);
    }

    @Test
    void adminConsoleIsHiddenWithoutAToken() {
        assertThat(rest.getForEntity("/admin/offices", String.class).getStatusCode().value()).isEqualTo(404);
    }

    // ---- Moyasar events beyond "paid" ----

    MockPaymentGateway mock() {
        return (MockPaymentGateway) gateway;
    }

    Invoice invoice(UUID id) {
        return TenantContext.call(office, () -> invoices.find(id).orElseThrow());
    }

    void event(String type, Map<String, Object> data) {
        rest.postForEntity("/webhooks/moyasar", Map.of("id", "evt_" + UUID.randomUUID(), "type", type, "live", false, "data", data), Map.class);
    }

    @Test
    void failedPaymentKeepsTheReasonButOnlyWhenMoyasarSaysSo() {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY));
        // A made-up payment id: Moyasar does not know it, so nothing is recorded.
        event("payment_failed", Map.of("id", "pay_forged", "invoice_id", inv.providerRef(), "source", Map.of("message", "x")));
        assertThat(invoice(inv.id()).lastFailureReason()).isNull();

        mock().record(new PaymentGateway.Payment("pay_f1", "failed", inv.totalHalalas(), 0, inv.providerRef(), "INSUFFICIENT_FUNDS"));
        event("payment_failed", Map.of("id", "pay_f1", "invoice_id", inv.providerRef()));
        Invoice after = invoice(inv.id());
        assertThat(after.lastFailureReason()).isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(after.lastFailureAt()).isNotNull();
        assertThat(after.status()).isEqualTo(Invoice.Status.DUE);
    }

    @Test
    void fullRefundTakesTheSubscriptionPeriodBackOnce() {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY));
        mock().pay(inv.providerRef());
        TenantContext.call(office, () -> billing.confirm(inv.id()));
        Instant paidUntil = TenantContext.call(office, () -> subscription.state().paidUntil());
        Instant trialEnd = TenantContext.call(office, () -> subscription.state().trialEndsAt());

        mock().record(new PaymentGateway.Payment("pay_r1", "refunded", inv.totalHalalas(), inv.totalHalalas(), inv.providerRef(), null));
        event("payment_refunded", Map.of("id", "pay_r1", "invoice_id", inv.providerRef()));
        Invoice after = invoice(inv.id());
        assertThat(after.status()).isEqualTo(Invoice.Status.REFUNDED);
        assertThat(after.refundedHalalas()).isEqualTo(inv.totalHalalas());
        // Paid during the trial: the month it bought is gone, back to the trial's end.
        Instant now = TenantContext.call(office, () -> subscription.state().paidUntil());
        assertThat(Duration.between(now, paidUntil).toDays()).isBetween(27L, 31L);
        assertThat(Duration.between(trialEnd, now).abs().toDays()).isLessThanOrEqualTo(3); // month lengths differ
        assertThat(kinds()).contains("REFUND");

        // Moyasar sends it again: nothing more is taken back.
        event("payment_refunded", Map.of("id", "pay_r1", "invoice_id", inv.providerRef()));
        assertThat(TenantContext.call(office, () -> subscription.state().paidUntil())).isEqualTo(now);
    }

    @Test
    void partialRefundIsRecordedAndTheSubscriptionStays() {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY));
        mock().pay(inv.providerRef());
        TenantContext.call(office, () -> billing.confirm(inv.id()));
        Instant paidUntil = TenantContext.call(office, () -> subscription.state().paidUntil());

        mock().record(new PaymentGateway.Payment("pay_p1", "paid", inv.totalHalalas(), 10_000, inv.providerRef(), null));
        event("payment_refunded", Map.of("id", "pay_p1", "invoice_id", inv.providerRef()));
        Invoice after = invoice(inv.id());
        assertThat(after.status()).isEqualTo(Invoice.Status.PAID);
        assertThat(after.refundedHalalas()).isEqualTo(10_000);
        assertThat(TenantContext.call(office, () -> subscription.state().paidUntil())).isEqualTo(paidUntil);
    }

    @Test
    void expiredPaymentPageIsReplacedWhenTheOfficePays() {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY));
        // Still good: «ادفع» gives the same page.
        assertThat(TenantContext.call(office, () -> billing.payPage(inv.id())).payUrl()).isEqualTo(inv.payUrl());

        // Moyasar says it expired (only believed because Moyasar's API says so too).
        event("invoice_expired", Map.of("id", inv.providerRef(), "status", "expired"));
        assertThat(TenantContext.call(office, () -> billing.payPage(inv.id())).payUrl()).isEqualTo(inv.payUrl());
        mock().setInvoiceStatus(inv.providerRef(), "expired");
        event("invoice_expired", Map.of("id", inv.providerRef(), "status", "expired"));
        Invoice renewed = TenantContext.call(office, () -> billing.payPage(inv.id()));
        assertThat(renewed.payUrl()).isNotEqualTo(inv.payUrl());
        assertThat(renewed.providerRef()).isNotEqualTo(inv.providerRef());

        // Paying on the new page is found from its own notification, and a new checkout does not reuse a dead page.
        mock().pay(renewed.providerRef());
        rest.postForEntity("/webhooks/moyasar", Map.of("id", renewed.providerRef()), Map.class);
        assertThat(invoice(inv.id()).status()).isEqualTo(Invoice.Status.PAID);
    }

    @Test
    void anInvoiceMadeAtAnotherVatRateIsNotReused() {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY));
        assertThat(TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY)).id()).isEqualTo(inv.id());
        // As if made before the rate changed (e.g. 15% before registration was dropped).
        TenantContext.run(office, () -> jdbc.sql("update invoices set vat_halalas = 0, total_halalas = subtotal_halalas where id = ?")
                .param(inv.id()).update());
        Invoice fresh = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY));
        assertThat(fresh.id()).isNotEqualTo(inv.id());
        assertThat(fresh.vatHalalas()).isEqualTo(Math.round(fresh.subtotalHalalas() * 0.15)).isPositive();
    }

    @Test
    void oldPageIsReplacedEvenWithoutANotification() {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY));
        TenantContext.run(office, () -> jdbc.sql("update invoices set pay_url_expires_at = now() - interval '1 day' where id = ?")
                .param(inv.id()).update());
        assertThat(TenantContext.call(office, () -> billing.payPage(inv.id())).payUrl()).isNotEqualTo(inv.payUrl());
        // And checkout makes a fresh invoice rather than handing out the dead page.
        TenantContext.run(office, () -> jdbc.sql("update invoices set pay_url_expires_at = now() - interval '1 day' where id = ?")
                .param(inv.id()).update());
        assertThat(TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY)).id()).isNotEqualTo(inv.id());
    }

    @Test
    void payoutProblemsNeedTheSecretToBeTrusted() {
        var res = rest.postForEntity("/webhooks/moyasar", Map.of("type", "payout_failed", "data", Map.of("id", "po_1", "amount", 100_00)), Map.class);
        assertThat(res.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(res.getBody().get("ok")).isEqualTo(false);
    }

    // ---- Receipts ----

    @Autowired BillingMail mail;

    <T> T waitFor(Supplier<T> read, Predicate<T> done) throws InterruptedException {
        T v = read.get();
        for (int i = 0; i < 50 && !done.test(v); i++) {
            Thread.sleep(100);
            v = read.get();
        }
        return v;
    }

    @Test
    @SuppressWarnings("unchecked")
    void receiptKeepsHowItWasPaid() throws Exception {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.MONTHLY));
        mock().pay(inv.providerRef());
        TenantContext.call(office, () -> billing.confirm(inv.id()));
        // Asked from the provider on the mail thread, then kept on the invoice.
        Map<String, Object> r = waitFor(() -> TenantContext.call(office, () -> receipts.of(inv.id())), m -> m.get("paidMethod") != null);
        assertThat(r.get("paidMethod")).isEqualTo("mada");
        assertThat(r.get("paidLast4")).isEqualTo("1111");
        assertThat((String) ((Map<String, Object>) r.get("office")).get("email")).endsWith("@bill.sa");
        assertThat(((Map<String, Object>) r.get("seller")).get("name")).isEqualTo("حداء");
        assertThat(BillingMail.method("mada", "1111")).isEqualTo("مدى •••• 1111");
        assertThat(Money.fromHalalas(22885)).isEqualTo("228.85 ريال");
    }

    @Test
    void bankTransferReceiptAndOneDueEmailPerInvoice() {
        Invoice inv = TenantContext.call(office, () -> billing.checkout(office, PlanLimits.Plan.GROWTH, Cycle.ANNUAL));
        TenantContext.run(office, () -> mail.due(inv));
        Timestamp first = TenantContext.call(office, () -> jdbc.sql("select due_emailed_at from invoices where id = ?")
                .param(inv.id()).query(Timestamp.class).single());
        assertThat(first).isNotNull();
        TenantContext.run(office, () -> mail.due(inv));
        assertThat(TenantContext.call(office, () -> jdbc.sql("select due_emailed_at from invoices where id = ?")
                .param(inv.id()).query(Timestamp.class).single())).isEqualTo(first);

        assertThat(TenantContext.call(office, () -> billing.markPaidByOperator(inv.id(), "TRX-778899"))).isTrue();
        Map<String, Object> r = TenantContext.call(office, () -> receipts.of(inv.id()));
        assertThat(r.get("paidMethod")).isEqualTo("MANUAL");
        assertThat(r.get("paidReference")).isEqualTo("TRX-778899");
    }

    private List<String> kinds() {
        return TenantContext.call(office, () -> jdbc.sql("select kind from office_alerts").query(String.class).list());
    }
}
