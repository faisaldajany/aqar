package sa.waslah.agent.listing;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.Amounts;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.text.Words;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * السومة للمالك: a bid goes to the property's owner on WhatsApp, and their answer settles it. They never hear who the customer
 * is, nor the customer who they are. An answer counts for the bid it answers: by the message its button is under, or, when
 * typed, only if one bid is waiting for them. What is not plainly a yes, a no or a price goes to the office.
 */
@Service
public class OwnerBids implements IncomingText {

    enum Answer { YES, NO, PRICE, ASKED_PRICE, OTHER }

    record Said(Answer answer, BigDecimal price) {
    }

    /** @param toOffice what the office should take over, or null */
    public record Settled(String reply, String toOffice) {
    }

    private record Bid(UUID id, UUID conversation, String title, BigDecimal amount, BigDecimal asked, boolean pending, Answer answer, BigDecimal price) {
    }

    /** Sent to one owner by themselves in a day; more wait in the portal. */
    static final int A_DAY = 5;
    private static final BigDecimal TOO_FAR = BigDecimal.valueOf(3);
    private static final Pattern YES = Pattern.compile("(?:نعم|ايه|اي|تمام|خلاص|انا)?\\s*موافق(?:ه|ة|ين)?(?:\\s*(?:عليها|على السوم[هة]|على السعر))?[\\s.!]*");
    private static final Pattern NO = Pattern.compile("(?:لا\\s*)?(?:مو|غير|مب|مهوب)\\s*موافق(?:ه|ة|ين)?[\\s.!]*|لا[\\s.!]*|(?:لا\\s*)?ما\\s*اوافق[\\s.!]*|ارفضها?[\\s.!]*|مرفوض[هة]?[\\s.!]*");
    private static final String OPEN = "owner_phone = ? and owner_asked_at > now() - interval '3 days' and (owner_answer is null or owner_answer in ('ASKED_PRICE', 'OTHER')) and status = 'PENDING'";

    private final JdbcClient jdbc;
    private final Bids bids;
    private final WhatsAppSender sender;
    private final PlanLimits plans;
    private final OfficeAlerts alerts;

    OwnerBids(JdbcClient jdbc, Bids bids, WhatsAppSender sender, PlanLimits plans, OfficeAlerts alerts) {
        this.jdbc = jdbc;
        this.bids = bids;
        this.sender = sender;
        this.plans = plans;
        this.alerts = alerts;
    }

    static Said read(String body) {
        String t = body == null ? "" : Words.plain(body).replaceAll("[أإآ]", "ا").trim();
        if (YES.matcher(t).matches()) return new Said(Answer.YES, null);
        if (NO.matcher(t).matches()) return new Said(Answer.NO, null);
        if (t.equals(WaTemplates.MY_PRICE)) return new Said(Answer.ASKED_PRICE, null);
        return Amounts.read(body).map(a -> new Said(Answer.PRICE, a)).orElse(new Said(Answer.OTHER, null));
    }

    /** By itself, for a property whose owner agreed to it. */
    @EventListener
    void received(Bids.Received e) {
        boolean wanted = plans.has(PlanLimits.Feature.OWNER_BIDS) && jdbc.sql("""
                        select l.owner_bids and l.owner_phone is not null and k.wa_id <> ?
                               and (b.owner_asked_at is null or b.owner_answered_at is not null or b.owner_asked_at < now() - interval '1 hour')
                               and (select count(*) from listing_bids x where x.owner_phone = l.owner_phone and x.owner_asked_at > now() - interval '1 day') < ?
                        from listing_bids b join listings l on l.id = b.listing_id
                        join conversations c on c.id = b.conversation_id join contacts k on k.id = c.contact_id where b.id = ?""")
                .params(ConversationStore.SANDBOX, A_DAY, e.bid()).query(Boolean.class).optional().orElse(false);
        if (wanted) send(e.bid());
    }

    /** The office sends it. */
    void ask(UUID bid) {
        plans.require(PlanLimits.Feature.OWNER_BIDS);
        String error = send(bid);
        if (error != null) throw ApiException.conflict("owner_not_asked", error);
    }

    /** Returns why it did not go out, or null. */
    private String send(UUID bid) {
        record Q(String phone, String name, String title, BigDecimal amount, BigDecimal reached) {
        }
        Q q = jdbc.sql("""
                        select l.owner_phone, coalesce(nullif(trim(l.owner_name), ''), 'مالكنا العزيز'), l.title || ' في ' || l.district, b.amount, l.price
                        from listing_bids b join listings l on l.id = b.listing_id where b.id = ? and b.status = 'PENDING'""").param(bid)
                .query((rs, n) -> new Q(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5))).optional().orElse(null);
        if (q == null) return "هذي السومة انتهت من قبل";
        if (q.phone() == null) return "أضف جوال المالك في صفحة العقار أولا";
        // Claimed first, so two presses ask once. The same amount is not asked twice while the owner thinks.
        int mine = jdbc.sql("""
                        update listing_bids set owner_phone = ?, owner_asked_at = now(), owner_asked_amount = amount, owner_wamid = null,
                               owner_answer = null, owner_price = null, owner_answered_at = null, owner_settled_at = null
                        where id = ? and status = 'PENDING' and amount = ?
                          and (owner_asked_at is null or owner_asked_amount <> amount or owner_answer is not null or owner_asked_at < now() - interval '3 days')""")
                .params(q.phone(), bid, q.amount()).update();
        if (mine == 0) return "السومة عند المالك، وننتظر رده";
        WhatsAppSender.Sent sent = sender.toPhone(q.phone(), WaTemplates.Kind.OWNER_BID,
                List.of(q.name(), q.title(), Money.riyals(q.amount()), Money.riyals(q.reached())),
                wamid -> jdbc.sql("update listing_bids set owner_wamid = ? where id = ?").params(wamid, bid).update());
        if (sent.ok()) return null;
        jdbc.sql("update listing_bids set owner_asked_at = null, owner_phone = null where id = ?").param(bid).update();
        return sent.error();
    }

    /** Keeps the owner's answer whether or not the agent may write in their chat; {@link #settle} acts on it. */
    @Override
    public void received(Text t) {
        if (t.asksToStop()) {
            jdbc.sql("update listings set owner_bids = false where owner_phone = ? and owner_bids").param(t.from()).update();
            return;
        }
        UUID bid = answered(t).orElse(null);
        if (bid == null) return;
        Said s = read(t.body());
        // They are talking to the office by now: only a real answer counts.
        if (s.answer() == Answer.OTHER && bid(bid).answer() == Answer.OTHER) return;
        jdbc.sql("update listing_bids set owner_answer = ?, owner_price = ?, owner_answered_at = now(), owner_settled_at = null where id = ?")
                .params(s.answer().name(), s.price(), bid).update();
        if (s.answer() == Answer.ASKED_PRICE) return; // their next message says it
        Bid b = bid(bid);
        alerts.raise(t.office(), "OWNER_BID", bid, "مالك «" + b.title() + "» رد على سومة " + Money.riyals(b.asked()) + ": " + switch (s.answer()) {
            case YES -> "موافق";
            case NO -> "ما وافق";
            case PRICE -> "يناسبه " + Money.riyals(s.price());
            default -> t.body().length() > 200 ? t.body().substring(0, 200) : t.body();
        }, "owner-bid-" + t.message());
    }

    private Optional<UUID> answered(Text t) {
        if (t.answerTo() != null) {
            Optional<UUID> asked = jdbc.sql("select id from listing_bids where owner_phone = ? and owner_wamid = ? and (owner_answer is null or owner_answer in ('ASKED_PRICE', 'OTHER'))")
                    .params(t.from(), t.answerTo()).query(UUID.class).optional();
            if (asked.isPresent()) return asked;
        }
        List<UUID> price = jdbc.sql("select id from listing_bids where owner_answer = 'ASKED_PRICE' and " + OPEN).param(t.from()).query(UUID.class).list();
        if (price.size() == 1) return Optional.of(price.get(0));
        List<UUID> open = jdbc.sql("select id from listing_bids where " + OPEN).param(t.from()).query(UUID.class).list();
        return open.size() == 1 && t.answerTo() == null ? Optional.of(open.get(0)) : Optional.empty();
    }

    /**
     * Acts on what this owner answered and nobody acted on yet, and says what to tell them. Empty when their message was not
     * about a bid.
     */
    public Optional<Settled> settle(String phone, String body) {
        List<UUID> mine = jdbc.sql("""
                        update listing_bids set owner_settled_at = now()
                        where owner_phone = ? and owner_answer is not null and owner_settled_at is null and owner_answered_at > now() - interval '1 hour' returning id""")
                .param(phone).query(UUID.class).list();
        if (!mine.isEmpty()) {
            List<Settled> all = mine.stream().map(id -> act(bid(id))).toList();
            String office = all.stream().map(Settled::toOffice).filter(x -> x != null).findFirst().orElse(null);
            return Optional.of(new Settled(String.join("\n", all.stream().map(Settled::reply).toList()), office));
        }
        // An answer that fits no bid, or one of several: said, never guessed.
        boolean answers = List.of(WaTemplates.AGREE, WaTemplates.DISAGREE, WaTemplates.MY_PRICE).contains(body == null ? "" : body.trim());
        int open = jdbc.sql("select count(*) from listing_bids where " + OPEN).param(phone).query(Integer.class).single();
        if (open > 1) return Optional.of(new Settled("عندك أكثر من سومة. رد على رسالة السومة نفسها عشان نعرف أي وحدة تقصد", null));
        boolean asked = answers && jdbc.sql("select exists(select 1 from listing_bids where owner_phone = ?)").param(phone).query(Boolean.class).single();
        return asked ? Optional.of(ENDED) : Optional.empty();
    }

    private static final Settled ENDED = new Settled("هذي السومة انتهت، والمكتب يبلغك بالجديد", null);

    private Settled act(Bid b) {
        if (!b.pending()) return ENDED;
        return switch (b.answer()) {
            case YES -> accept(b);
            case NO -> {
                bids.reject(b.id());
                tell(b, "ما وافق المالك على سومتك على " + b.title() + ": " + Money.riyals(b.amount()) + ". تبي ترفعها؟");
                yield new Settled("وصلنا ردك، ونبلغ المشتري", null);
            }
            case PRICE -> price(b);
            case ASKED_PRICE -> new Settled("كم السعر اللي يناسبك؟ اكتبه كامل، مثل 1,250,000", null);
            case OTHER -> new Settled("وصلنا ردك، والمكتب يتواصل معك", "مالك «" + b.title() + "» رد على سومة " + Money.riyals(b.asked()));
        };
    }

    private Settled accept(Bid b) {
        // They said yes to the amount they saw. The customer may have changed it since.
        if (b.amount().compareTo(b.asked()) != 0) {
            send(b.id());
            return new Settled("السومة تغيرت إلى " + Money.riyals(b.amount()) + ". أرسلناها لك من جديد عشان تأكدها", null);
        }
        try {
            if (Boolean.FALSE.equals(bids.accept(b.id()).get("told"))) notTold(b);
        } catch (ApiException e) {
            return ENDED;
        }
        return new Settled("تم. اعتمدنا " + Money.riyals(b.amount()) + " على " + b.title() + "، والمكتب يكمل معك", null);
    }

    private Settled price(Bid b) {
        boolean sensible = b.price().compareTo(b.asked()) > 0 && b.price().compareTo(b.asked().multiply(TOO_FAR)) <= 0;
        if (!sensible) {
            jdbc.sql("update listing_bids set owner_answer = 'ASKED_PRICE', owner_price = null where id = ?").param(b.id()).update();
            return new Settled("السومة " + Money.riyals(b.asked()) + ". إذا تناسبك اكتب موافق، وإذا يناسبك سعر أعلى اكتبه كامل، مثل 1,250,000", null);
        }
        tell(b, "رد المالك على سومتك على " + b.title() + ": يناسبه " + Money.riyals(b.price()) + ". تبي ترفع سومتك له؟");
        return new Settled("وصلنا، ونبلغ المشتري إن اللي يناسبك " + Money.riyals(b.price()), null);
    }

    private void tell(Bid b, String text) {
        if (!sender.toCustomer(b.conversation(), new WhatsAppSender.Message(text, null, List.of(), text)).ok()) notTold(b);
    }

    private void notTold(Bid b) {
        alerts.raise(TenantContext.require(), "BID_NOT_TOLD", b.conversation(), "رد المالك على السومة على «" + b.title() + "» وما وصل العميل، لأن آخر رسالة منه قبل أكثر من 24 ساعة. بلغه بنفسك",
                "bid-not-told-" + b.id() + "-" + b.answer());
    }

    private Bid bid(UUID id) {
        return jdbc.sql("""
                        select b.id, b.conversation_id, l.title || ' في ' || l.district, b.amount, coalesce(b.owner_asked_amount, b.amount), b.status = 'PENDING', b.owner_answer, b.owner_price
                        from listing_bids b join listings l on l.id = b.listing_id where b.id = ?""").param(id).query(OwnerBids::row).single();
    }

    private static Bid row(ResultSet rs, int n) throws SQLException {
        return new Bid(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBoolean(6),
                rs.getString(7) == null ? null : Answer.valueOf(rs.getString(7)), rs.getBigDecimal(8));
    }
}
