package sa.waslah.agent.billing;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.ApiException;

/** The provider's hosted payment page of each invoice. */
@Component
public class PayPages {

    /** Moyasar's hosted pages work for 7 days; a page this close to the end is replaced rather than handed out. */
    static final String STILL_GOOD = "pay_url is not null and pay_url_expires_at > now() + interval '30 minutes'";

    static final Duration LIFETIME = Duration.ofDays(7);

    private final JdbcClient jdbc;
    private final PaymentGateways gateways;
    private final BillingProperties props;

    public PayPages(JdbcClient jdbc, PaymentGateways gateways, BillingProperties props) {
        this.jdbc = jdbc;
        this.gateways = gateways;
        this.props = props;
    }

    boolean stillGood(UUID invoice) {
        return jdbc.sql("select " + STILL_GOOD + " from invoices where id = ?").param(invoice).query(Boolean.class).single();
    }

    static ApiException unavailable() {
        return ApiException.badGateway("payment_unavailable", "تعذّر فتح صفحة الدفع الآن. حاول بعد قليل.");
    }

    /** A hosted payment page for the invoice, from the office's gateway; replaces the one it had. */
    void attach(UUID officeId, UUID id, String number, long totalHalalas, String description) {
        String success = props.portalBaseUrl() + "/billing?invoice=" + id;
        String callback = props.apiBaseUrl() == null || props.apiBaseUrl().isBlank() ? null
                : props.apiBaseUrl() + "/webhooks/moyasar";
        if (callback != null && MoyasarWebhookAuth.configured(props.moyasarWebhookSecret())) {
            callback += "?token=" + MoyasarWebhookAuth.callbackToken(props.moyasarWebhookSecret());
        }
        PaymentGateway gateway = gateways.forOffice(officeId);
        PaymentGateway.Checkout c = gateway.create(totalHalalas, description + " — " + number, id.toString(), success, callback);
        jdbc.sql("update invoices set provider = ?, provider_ref = ?, pay_url = ?, pay_url_expires_at = ? where id = ?")
                .params(gateway.name(), c.providerRef(), c.url(), Timestamp.from(Instant.now().plus(LIFETIME)), id).update();
        jdbc.sql("insert into billing_refs (provider_ref, office_id, invoice_id) values (?, ?, ?) on conflict do nothing")
                .params(c.providerRef(), officeId, id).update();
    }

    /** The provider says the page expired or was canceled: the next «ادفع» makes a new one. */
    public void gone(UUID invoiceId, String providerRef) {
        jdbc.sql("update invoices set pay_url_expires_at = now() where id = ? and status = 'DUE' and provider_ref = ?")
                .params(invoiceId, providerRef).update();
    }

    /** A declined attempt on the payment page, with the provider's reason: shown on the billing page and in /ops. */
    public void failed(UUID invoiceId, String reason) {
        String r = reason == null || reason.isBlank() ? null : reason.length() > 300 ? reason.substring(0, 300) : reason.trim();
        jdbc.sql("update invoices set last_failure_at = now(), last_failure_reason = ? where id = ? and status = 'DUE'")
                .params(r, invoiceId).update();
    }
}
