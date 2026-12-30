package sa.waslah.agent.billing;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.common.ApiException;

/** The promo codes there are. Kept by the Hidaa team; not an office's data. */
@Service
public class PromoCodes {

    static final List<String> FIELDS = List.of("id", "code", "kind", "percent_off", "amount_off_halalas",
            "trial_days", "duration_periods", "plans", "cycles", "new_customers_only", "max_redemptions", "redemptions",
            "starts_at", "expires_at", "active", "note", "created_at", "affiliate_id");

    private static final String COLUMNS = String.join(", ", FIELDS);

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Referrals referrals;

    public PromoCodes(JdbcClient jdbc, TransactionTemplate tx, Referrals referrals) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.referrals = referrals;
    }

    public Optional<Promo> find(String code) {
        String c = Promo.normalize(code);
        if (c.isEmpty()) return Optional.empty();
        return jdbc.sql("select " + COLUMNS + " from promo_codes where code = ?").param(c).query(PromoCodes::map).optional();
    }

    public Optional<Promo> byId(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from promo_codes where id = ?").param(id).query(PromoCodes::map).optional();
    }

    public List<Promo> list() {
        return jdbc.sql("select " + COLUMNS + " from promo_codes order by created_at desc").query(PromoCodes::map).list();
    }

    /** A marketer's codes, newest first. */
    public List<Promo> forAffiliate(UUID affiliateId) {
        return jdbc.sql("select " + COLUMNS + " from promo_codes where affiliate_id = ? order by created_at desc")
                .param(affiliateId).query(PromoCodes::map).list();
    }

    public Promo create(NewPromo n) {
        PromoTerms f = PromoTerms.of(n);
        return tx.execute(status -> {
            if (find(f.code()).isPresent()) throw ApiException.conflict("code_taken", "هذا الكود موجود.");
            requireActiveAffiliate(n.affiliateId());
            oneActiveCodePerMarketer(n.affiliateId(), null);
            UUID id = jdbc.sql("""
                            insert into promo_codes (code, kind, percent_off, amount_off_halalas, trial_days, duration_periods, plans,
                                                     cycles, new_customers_only, max_redemptions, starts_at, expires_at, note, affiliate_id)
                            values (?, ?, ?, ?, ?, ?, string_to_array(?, ','), string_to_array(?, ','), ?, ?, ?, ?, ?, ?) returning id""")
                    .params(f.code(), f.kind().name(), f.percent(), f.amount(), f.trial(), f.duration(), String.join(",", f.plans()),
                            String.join(",", f.cycles()), f.newOnly(), f.max(),
                            f.starts() == null ? null : Timestamp.from(f.starts()), f.expires() == null ? null : Timestamp.from(f.expires()),
                            f.note(), n.affiliateId())
                    .query(UUID.class).single();
            return byId(id).orElseThrow();
        });
    }

    /**
     * Edits a code. Until an office uses it, everything can change. Once used, its terms (the code itself, the kind,
     * the discount, and how many payments it covers) stay as they are, so offices already on it are not repriced; for
     * other terms, create a new code and switch this one off. The rest can change: dates, limit (not below the uses so
     * far), plans, cycles, new customers only, note, and the marketer. A new marketer takes over the code's current
     * clients from now on; what the previous marketer earned stays theirs.
     */
    public Promo update(UUID id, NewPromo n) {
        PromoTerms f = PromoTerms.of(n);
        return tx.execute(status -> {
            Promo old = jdbc.sql("select " + COLUMNS + " from promo_codes where id = ? for update").param(id)
                    .query(PromoCodes::map).optional()
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "no_promo", "الكود غير موجود."));
            if (old.redemptions() > 0 && (!f.code().equals(old.code()) || f.kind() != old.kind()
                    || !Objects.equals(f.percent(), old.percentOff()) || !Objects.equals(f.amount(), old.amountOffHalalas())
                    || !Objects.equals(f.trial(), old.trialDays()) || !Objects.equals(f.duration(), old.durationPeriods()))) {
                throw ApiException.conflict("promo_in_use", "استُخدم هذا الكود، فلا يتغير الكود ولا الخصم ولا عدد دفعاته حتى لا يتغير السعر "
                        + "على المكاتب التي تستخدمه. لعرض جديد أنشئ كوداً جديداً وأوقف هذا.");
            }
            if (!f.code().equals(old.code()) && find(f.code()).isPresent()) {
                throw ApiException.conflict("code_taken", "هذا الكود موجود.");
            }
            // A code keeps its marketer even after the marketer is switched off; a new one must be active.
            if (!Objects.equals(n.affiliateId(), old.affiliateId())) {
                requireActiveAffiliate(n.affiliateId());
                if (old.active()) oneActiveCodePerMarketer(n.affiliateId(), id);
            }
            if (f.max() != null && f.max() < old.redemptions()) {
                throw ApiException.badRequest("bad_max", "استُخدم الكود " + old.redemptions() + " مرة، فالحد الأقصى لا يقل عن ذلك.");
            }
            jdbc.sql("""
                            update promo_codes set code = ?, kind = ?, percent_off = ?, amount_off_halalas = ?, trial_days = ?,
                                   duration_periods = ?, plans = string_to_array(?, ','), cycles = string_to_array(?, ','),
                                   new_customers_only = ?, max_redemptions = ?, starts_at = ?, expires_at = ?, note = ?, affiliate_id = ?
                            where id = ?""")
                    .params(f.code(), f.kind().name(), f.percent(), f.amount(), f.trial(), f.duration(), String.join(",", f.plans()),
                            String.join(",", f.cycles()), f.newOnly(), f.max(),
                            f.starts() == null ? null : Timestamp.from(f.starts()), f.expires() == null ? null : Timestamp.from(f.expires()),
                            f.note(), n.affiliateId(), id)
                    .update();
            if (!Objects.equals(n.affiliateId(), old.affiliateId())) referrals.reassign(id, n.affiliateId());
            return byId(id).orElseThrow();
        });
    }

    public void setActive(UUID id, boolean active) {
        tx.executeWithoutResult(status -> {
            Promo p = byId(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "no_promo", "الكود غير موجود."));
            if (active && !p.active()) oneActiveCodePerMarketer(p.affiliateId(), id);
            jdbc.sql("update promo_codes set active = ? where id = ?").params(active, id).update();
        });
    }

    private void requireActiveAffiliate(UUID affiliateId) {
        if (affiliateId != null && !jdbc.sql("select exists(select 1 from affiliates where id = ? and active)")
                .param(affiliateId).query(Boolean.class).single()) {
            throw ApiException.badRequest("bad_affiliate", "المسوّق غير موجود أو موقوف.");
        }
    }

    /**
     * A marketer has one active code at a time: to change what they offer, edit their code, or switch it off first.
     * Serialized per marketer (row lock), so two requests cannot both add one.
     */
    private void oneActiveCodePerMarketer(UUID affiliateId, UUID exceptCode) {
        if (affiliateId == null) return;
        jdbc.sql("select id from affiliates where id = ? for update").param(affiliateId).query(UUID.class).optional();
        jdbc.sql("select code from promo_codes where affiliate_id = ? and active and id <> ? order by created_at limit 1")
                .params(affiliateId, exceptCode == null ? new UUID(0, 0) : exceptCode).query(String.class).optional()
                .ifPresent(code -> {
                    throw ApiException.conflict("affiliate_has_code", "لهذا المسوّق كود فعّال: " + code
                            + ". عدّله، أو أوقفه قبل أن تعطيه كوداً آخر.");
                });
    }

    static Promo map(ResultSet rs, int n) throws SQLException {
        return new Promo(rs.getObject("id", UUID.class), rs.getString("code"), Promo.Kind.valueOf(rs.getString("kind")),
                (Integer) rs.getObject("percent_off"), rs.getObject("amount_off_halalas") == null ? null : rs.getLong("amount_off_halalas"),
                (Integer) rs.getObject("trial_days"), (Integer) rs.getObject("duration_periods"),
                strings(rs.getArray("plans")), strings(rs.getArray("cycles")), rs.getBoolean("new_customers_only"),
                (Integer) rs.getObject("max_redemptions"), rs.getInt("redemptions"), instant(rs.getTimestamp("starts_at")),
                instant(rs.getTimestamp("expires_at")), rs.getBoolean("active"), rs.getString("note"),
                rs.getTimestamp("created_at").toInstant(), rs.getObject("affiliate_id", UUID.class));
    }

    private static List<String> strings(Array a) throws SQLException {
        if (a == null) return List.of();
        Object raw = a.getArray();
        if (!(raw instanceof String[] arr)) return List.of();
        return new ArrayList<>(Arrays.stream(arr).filter(s -> s != null && !s.isBlank()).toList());
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
