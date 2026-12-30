package sa.waslah.agent.billing;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** The printable receipt: the invoice, how it was paid, the office, and the seller. */
@Service
public class Receipts {

    private final JdbcClient jdbc;
    private final Invoices invoices;
    private final BillingProperties props;

    public Receipts(JdbcClient jdbc, Invoices invoices, BillingProperties props) {
        this.jdbc = jdbc;
        this.invoices = invoices;
        this.props = props;
    }

    /** Everything the printable receipt shows: the invoice, how it was paid, the office, and the seller. */
    public Map<String, Object> of(UUID invoiceId) {
        Invoice inv = invoices.require(invoiceId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("invoice", inv);
        jdbc.sql("select paid_method, paid_last4, paid_reference from invoices where id = ?").param(invoiceId)
                .query((rs, n) -> {
                    out.put("paidMethod", rs.getString(1));
                    out.put("paidLast4", rs.getString(2));
                    out.put("paidReference", rs.getString(3));
                    return null;
                }).list();
        UUID officeId = invoices.officeOf(invoiceId);
        Map<String, Object> office = new LinkedHashMap<>();
        jdbc.sql("select name, fal_license from offices").query((rs, n) -> {
            office.put("name", rs.getString(1));
            office.put("falLicense", rs.getString(2));
            return null;
        }).list();
        office.put("email", jdbc.sql("select email from users where office_id = ? and role = 'OWNER' and disabled_at is null order by created_at limit 1")
                .param(officeId).query(String.class).optional().orElse(null));
        out.put("office", office);
        Map<String, Object> seller = new LinkedHashMap<>();
        seller.put("name", props.sellerName());
        seller.put("vatNumber", props.sellerVatNumber());
        seller.put("cr", props.sellerCr());
        seller.put("address", props.sellerAddress());
        out.put("seller", seller);
        out.put("vatPercent", props.vatPercent());
        out.put("test", PaymentGateways.TEST.equals(inv.provider()));
        return out;
    }
}
