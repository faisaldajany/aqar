package sa.waslah.agent.office;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.tenant.TenantContext;

/** Every office, for the jobs that run on a timer and for the operator's pages. */
@Component
public class Offices {

    private static final Logger log = LoggerFactory.getLogger(Offices.class);

    private final JdbcClient jdbc;

    public Offices(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The offices table shows nothing outside an office (row-level security), so the list comes from users. */
    public List<UUID> ids() {
        return jdbc.sql("select distinct office_id from users").query(UUID.class).list();
    }

    /**
     * Does a job for each office, as that office. One that fails is logged and does not stop the others.
     *
     * @param job what it is, for the log
     * @return how many offices there are
     */
    public int each(String job, Consumer<UUID> work) {
        List<UUID> all = ids();
        for (UUID office : all) {
            try {
                TenantContext.run(office, () -> work.accept(office));
            } catch (RuntimeException e) {
                log.warn("{} failed for office {}: {}", job, office, e.getMessage());
            }
        }
        return all.size();
    }
}
