package sa.waslah.agent.admin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.tenant.TenantContext;

/**
 * Deletes an office and everything it owns, in one transaction: its users, WhatsApp link, customers, conversations,
 * listings and photos, bookings, unpaid invoices and the rest. It cannot be undone.
 *
 * The tables are not listed here. Every table with an office_id column is the office's, and the order comes from the
 * database's own foreign keys (a table is emptied once nothing still to be emptied points at it), so a table added
 * later is covered without touching this class. ops_audit is kept: it is the record that the deletion happened.
 *
 * An office that has paid is refused: its invoices and receipts are financial records that must be kept. Suspend it
 * instead.
 */
@Service
public class OfficeDeletion {

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;

    public OfficeDeletion(JdbcClient jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    /** What stands in the way of deleting this office, or null when it can be deleted. Runs under the office's tenant. */
    public String blocker(UUID office) {
        return TenantContext.call(office, () -> {
            int paid = jdbc.sql("select count(*) from invoices where status in ('PAID', 'REFUNDED')").query(Integer.class).single();
            return paid > 0
                    ? "للمكتب " + paid + " فاتورة مدفوعة، وسجلاتها المالية يجب أن تبقى. أوقف المكتب بدل حذفه."
                    : null;
        });
    }

    /** Deletes the office. Returns how many rows went from each table that had any. */
    public Map<String, Integer> delete(UUID office) {
        String blocker = blocker(office);
        if (blocker != null) throw ApiException.conflict("office_has_payments", blocker);
        return TenantContext.call(office, () -> tx.execute(s -> {
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (String child : List.of("password_resets", "email_confirmations")) {
                int n = jdbc.sql("delete from " + child + " where user_id in (select id from users where office_id = ?)")
                        .param(office).update();
                if (n > 0) counts.put(child, n);
            }
            for (String table : order()) {
                int n = jdbc.sql("delete from " + table + " where office_id = ?").param(office).update();
                if (n > 0) counts.put(table, n);
            }
            int gone = jdbc.sql("delete from offices where id = ?").param(office).update();
            if (gone != 1) throw ApiException.notFound("no_office", "المكتب غير موجود.");
            return counts;
        }));
    }

    /** The office's tables, children before the tables they reference. Names come from the catalog, never from input. */
    List<String> order() {
        Set<String> left = new HashSet<>(jdbc.sql("""
                        select c.table_name from information_schema.columns c
                        join information_schema.tables t on t.table_schema = c.table_schema and t.table_name = c.table_name
                        where c.table_schema = 'public' and c.column_name = 'office_id' and t.table_type = 'BASE TABLE'
                          and c.table_name not in ('ops_audit', 'offices')""")
                .query(String.class).list());
        // child -> parent, among the office's tables.
        List<String[]> refs = jdbc.sql("""
                        select child.relname, parent.relname from pg_constraint k
                        join pg_class child on child.oid = k.conrelid
                        join pg_class parent on parent.oid = k.confrelid
                        join pg_namespace n on n.oid = child.relnamespace
                        where k.contype = 'f' and n.nspname = 'public' and child.oid <> parent.oid""")
                .query((rs, i) -> new String[] {rs.getString(1), rs.getString(2)}).list();
        List<String> out = new ArrayList<>();
        while (!left.isEmpty()) {
            List<String> free = left.stream()
                    .filter(t -> refs.stream().noneMatch(r -> r[1].equals(t) && left.contains(r[0])))
                    .sorted().toList();
            if (free.isEmpty()) throw new IllegalStateException("Office tables reference each other in a cycle: " + left);
            out.addAll(free);
            free.forEach(left::remove);
        }
        return out;
    }
}
