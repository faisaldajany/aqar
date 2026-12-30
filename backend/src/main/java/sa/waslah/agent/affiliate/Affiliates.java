package sa.waslah.agent.affiliate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.common.ApiException;

/** Hidaa's marketers, as the team keeps them: who they are, their rate, and paying them. */
@Service
public class Affiliates {

    public record NewAffiliate(String fullName, String email, String phone, BigDecimal commissionPercent, String iban, String note) {
    }

    public record Changes(String fullName, String phone, BigDecimal commissionPercent, String iban, String note, Boolean active) {
    }

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;

    public Affiliates(JdbcClient jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    public UUID create(NewAffiliate n) {
        if (n == null) throw ApiException.badRequest("bad_affiliate", "بيانات المسوّق ناقصة.");
        String name = text(n.fullName(), 100);
        if (name == null) throw ApiException.badRequest("bad_name", "«الاسم»: مطلوب.");
        String email = PartnerAuth.normalizeEmail(n.email());
        if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || email.length() > 200) {
            throw ApiException.badRequest("bad_email", "«البريد الإلكتروني»: اكتب بريداً صحيحاً.");
        }
        BigDecimal rate = rate(n.commissionPercent());
        if (jdbc.sql("select exists(select 1 from affiliates where email = ?)").param(email).query(Boolean.class).single()) {
            throw ApiException.conflict("email_taken", "يوجد مسوّق بهذا البريد.");
        }
        return jdbc.sql("""
                        insert into affiliates (full_name, email, phone, commission_percent, iban, note)
                        values (?, ?, ?, ?, ?, ?) returning id""")
                .params(name, email, text(n.phone(), 30), rate, iban(n.iban()), text(n.note(), 300))
                .query(UUID.class).single();
    }

    public void update(UUID id, Changes c) {
        require(id);
        if (c == null) return;
        if (c.fullName() != null) {
            String name = text(c.fullName(), 100);
            if (name == null) throw ApiException.badRequest("bad_name", "«الاسم»: مطلوب.");
            jdbc.sql("update affiliates set full_name = ? where id = ?").params(name, id).update();
        }
        if (c.commissionPercent() != null) {
            jdbc.sql("update affiliates set commission_percent = ? where id = ?").params(rate(c.commissionPercent()), id).update();
        }
        if (c.phone() != null) jdbc.sql("update affiliates set phone = ? where id = ?").params(text(c.phone(), 30), id).update();
        if (c.iban() != null) jdbc.sql("update affiliates set iban = ? where id = ?").params(iban(c.iban()), id).update();
        if (c.note() != null) jdbc.sql("update affiliates set note = ? where id = ?").params(text(c.note(), 300), id).update();
        if (c.active() != null) jdbc.sql("update affiliates set active = ? where id = ?").params(c.active(), id).update();
    }

    public List<Map<String, Object>> list() {
        return jdbc.sql("""
                        select a.id, a.full_name, a.email, a.phone, a.commission_percent, a.active, a.password_hash is not null,
                               a.last_login_at, a.created_at,
                               (select count(*) from promo_codes p where p.affiliate_id = a.id),
                               (select count(*) from affiliate_clients ac join promo_codes p on p.id = ac.promo_code_id
                                 where ac.affiliate_id = a.id and p.active),
                               (select coalesce(sum(amount_halalas), 0) from affiliate_commissions c where c.affiliate_id = a.id and c.payout_id is null),
                               (select coalesce(sum(amount_halalas), 0) from affiliate_commissions c where c.affiliate_id = a.id and c.payout_id is not null)
                        from affiliates a order by a.created_at desc""")
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject(1, UUID.class));
                    m.put("fullName", rs.getString(2));
                    m.put("email", rs.getString(3));
                    m.put("phone", rs.getString(4));
                    m.put("commissionPercent", rs.getBigDecimal(5));
                    m.put("active", rs.getBoolean(6));
                    m.put("hasPassword", rs.getBoolean(7));
                    m.put("lastLoginAt", iso(rs.getTimestamp(8)));
                    m.put("createdAt", iso(rs.getTimestamp(9)));
                    m.put("codes", rs.getInt(10));
                    m.put("clients", rs.getInt(11));
                    m.put("pendingHalalas", rs.getLong(12));
                    m.put("paidHalalas", rs.getLong(13));
                    return m;
                }).list();
    }

    /** Marketers to pick from when creating a code. */
    public List<Map<String, Object>> options() {
        return jdbc.sql("select id, full_name, commission_percent from affiliates where active order by full_name")
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject(1, UUID.class));
                    m.put("fullName", rs.getString(2));
                    m.put("commissionPercent", rs.getBigDecimal(3));
                    return m;
                }).list();
    }

    /** Pays out everything pending (a bank transfer the team made). */
    public Map<String, Object> payout(UUID id, String reference, String note) {
        require(id);
        return tx.execute(status -> {
            jdbc.sql("select id from affiliates where id = ? for update").param(id).query(UUID.class).single();
            List<Object[]> pending = jdbc.sql("""
                            select id, amount_halalas from affiliate_commissions where affiliate_id = ? and payout_id is null for update""")
                    .param(id).query((rs, n) -> new Object[]{rs.getObject(1, UUID.class), rs.getLong(2)}).list();
            long total = pending.stream().mapToLong(r -> (Long) r[1]).sum();
            if (total <= 0) throw ApiException.conflict("nothing_due", "لا يوجد مبلغ مستحق لهذا المسوّق.");
            UUID payout = jdbc.sql("insert into affiliate_payouts (affiliate_id, amount_halalas, reference, note) values (?, ?, ?, ?) returning id")
                    .params(id, total, text(reference, 100), text(note, 300)).query(UUID.class).single();
            for (Object[] r : pending) {
                jdbc.sql("update affiliate_commissions set payout_id = ? where id = ?").params(payout, r[0]).update();
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", payout);
            m.put("amountHalalas", total);
            m.put("entries", pending.size());
            return m;
        });
    }

    Map<String, Object> require(UUID id) {
        return jdbc.sql("""
                        select id, full_name, email, phone, commission_percent, active, password_hash is not null, last_login_at,
                               created_at, iban, note from affiliates where id = ?""")
                .param(id).query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject(1, UUID.class));
                    m.put("fullName", rs.getString(2));
                    m.put("email", rs.getString(3));
                    m.put("phone", rs.getString(4));
                    m.put("commissionPercent", rs.getBigDecimal(5));
                    m.put("active", rs.getBoolean(6));
                    m.put("hasPassword", rs.getBoolean(7));
                    m.put("lastLoginAt", iso(rs.getTimestamp(8)));
                    m.put("createdAt", iso(rs.getTimestamp(9)));
                    m.put("iban", rs.getString(10));
                    m.put("note", rs.getString(11));
                    return m;
                }).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "no_affiliate", "المسوّق غير موجود."));
    }

    static BigDecimal rate(BigDecimal r) {
        if (r == null || r.signum() <= 0 || r.compareTo(BigDecimal.valueOf(100)) > 0 || r.stripTrailingZeros().scale() > 2) {
            throw ApiException.badRequest("bad_rate", "«نسبة العمولة»: من 0.01 إلى 100.");
        }
        return r;
    }

    static String iban(String s) {
        String v = s == null ? "" : s.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if (v.isEmpty()) return null;
        if (!v.matches("SA[0-9A-Z]{22}")) throw ApiException.badRequest("bad_iban", "«الآيبان»: يبدأ بـ SA ثم 22 خانة.");
        return v;
    }

    static String text(String s, int max) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static String iso(Timestamp t) {
        return t == null ? null : t.toInstant().toString();
    }
}
