package sa.waslah.agent.whatsapp;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.config.WaslahProperties;
import sa.waslah.agent.tenant.TenantContext;

/**
 * The numbers made by «ربط تجريبي» while Hidaa ran without Meta. No customer can write to them, and once Hidaa talks to
 * Meta they only stand in the way of the office's real number, so they are disconnected when it starts that way.
 * Their conversations stay readable, as with any number that is disconnected.
 */
@Component
class TestNumbers implements ApplicationRunner {

    static final String PREFIX = "mock-pn-";
    private static final Logger log = LoggerFactory.getLogger(TestNumbers.class);

    private record Route(UUID office, String phone) {
    }

    private final WaslahProperties props;
    private final JdbcClient jdbc;
    private final WaAccounts accounts;
    private final TransactionTemplate tx;

    TestNumbers(WaslahProperties props, JdbcClient jdbc, WaAccounts accounts, TransactionTemplate tx) {
        this.props = props;
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (props.whatsapp().isMock()) return;
        try {
            int n = disconnect();
            if (n > 0) log.info("Disconnected {} test WhatsApp numbers", n);
        } catch (RuntimeException e) {
            log.warn("Test WhatsApp numbers not disconnected: {}", e.getMessage()); // never a reason not to start
        }
    }

    int disconnect() {
        List<Route> routes = jdbc.sql("select office_id, phone_number_id from wa_phone_routes where phone_number_id like ?").param(PREFIX + "%")
                .query((rs, n) -> new Route(rs.getObject(1, UUID.class), rs.getString(2))).list();
        for (Route r : routes) {
            TenantContext.run(r.office(), () -> tx.executeWithoutResult(s -> accounts.byPhoneNumberId(r.phone()).ifPresent(accounts::disconnect)));
        }
        return routes.size();
    }
}
