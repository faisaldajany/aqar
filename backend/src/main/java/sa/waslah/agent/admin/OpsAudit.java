package sa.waslah.agent.admin;

import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.ClientIp;

/** The record of every change the Hidaa team makes: what, to which office, from which address (hashed). Never edited. */
@Component
public class OpsAudit {

    static final int DETAIL = 500;

    private final JdbcClient jdbc;
    /** Spring's stand-in for whichever request is being answered. */
    private final HttpServletRequest current;

    public OpsAudit(JdbcClient jdbc, HttpServletRequest current) {
        this.jdbc = jdbc;
        this.current = current;
    }

    public void record(String action, UUID office, String target, String detail) {
        jdbc.sql("insert into ops_audit (action, office_id, target, detail, ip_hash) values (?, ?, ?, ?, ?)")
                .params(action, office, target, detail == null || detail.length() <= DETAIL ? detail : detail.substring(0, DETAIL),
                        ClientIp.hash(current, "ops"))
                .update();
    }

    /** The latest first, for one office or for all (null). */
    List<Map<String, Object>> latest(UUID office, int limit) {
        return jdbc.sql("select at, action, office_id, target, detail from ops_audit"
                        + (office == null ? "" : " where office_id = :office") + " order by at desc limit :lim")
                .params(office == null ? Map.<String, Object>of("lim", limit) : Map.<String, Object>of("office", office, "lim", limit))
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("at", rs.getTimestamp(1).toInstant().toString());
                    m.put("action", rs.getString(2));
                    m.put("officeId", rs.getObject(3, UUID.class));
                    m.put("target", rs.getString(4));
                    m.put("detail", rs.getString(5));
                    return m;
                }).list();
    }
}
