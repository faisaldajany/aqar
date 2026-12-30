package sa.waslah.agent.listing;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.billing.BillingProperties;
import sa.waslah.agent.whatsapp.WaAccounts;

/** What every page anyone can open has in common: its address, whether the office is open, and the way to its WhatsApp. */
@Component
public class PublicPages {

    private static final String ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz";
    private static final SecureRandom RANDOM = new SecureRandom();

    /** As an ad must name it. */
    public record Office(String name, String falLicense, boolean open) {
    }

    private final JdbcClient jdbc;
    private final WaAccounts accounts;
    private final BillingProperties billing;

    PublicPages(JdbcClient jdbc, WaAccounts accounts, BillingProperties billing) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.billing = billing;
    }

    public String address(String path) {
        String b = billing.portalBaseUrl() == null ? "" : billing.portalBaseUrl().trim();
        return (b.endsWith("/") ? b.substring(0, b.length() - 1) : b) + path;
    }

    /** Runs as the office. Not open while Hidaa has it suspended. */
    public Office office() {
        return jdbc.sql("select name, fal_license, suspended_at is null from offices")
                .query((rs, n) -> new Office(rs.getString(1), rs.getString(2), rs.getBoolean(3))).optional()
                .orElse(new Office("", "", false));
    }

    /** The office's main number as wa.me wants it: digits only, with the country code. Runs as the office. */
    public Optional<String> whatsappNumber() {
        return accounts.numbers().stream().filter(WaAccounts.Number::main).map(WaAccounts.Number::displayPhone)
                .map(p -> p == null ? "" : p.replaceAll("\\D", "")).filter(p -> p.length() >= 8).findFirst();
    }

    /** Opens WhatsApp on this number with the message written. */
    public static URI whatsapp(String number, String text) {
        return URI.create("https://wa.me/" + number + "?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20"));
    }

    /** Letters and digits nobody mixes up when reading them out. */
    public static String code(int length) {
        StringBuilder b = new StringBuilder(length);
        for (int i = 0; i < length; i++) b.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return b.toString();
    }
}
