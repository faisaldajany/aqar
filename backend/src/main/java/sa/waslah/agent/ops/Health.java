package sa.waslah.agent.ops;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Public liveness check through the load balancer (actuator runs on an internal port): 200 when the API is up and
 * the database answers, 503 otherwise. No data in the response.
 */
@Service
public class Health {

    private final JdbcClient jdbc;

    public Health(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean ok() {
        try {
            jdbc.sql("select 1").query(Integer.class).single();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
