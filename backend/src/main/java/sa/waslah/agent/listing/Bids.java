package sa.waslah.agent.listing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.conversation.ConversationStore.Sender;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.whatsapp.OutboundMessageService;

/**
 * السوم. A customer bids in the chat (the agent's place_bid), the office accepts or turns it down, and an accepted bid is
 * the listing's price from then on: what the next customer is told. Until then nobody else hears of it, so a bid that is
 * a mistake or a joke does not move the price.
 */
@Service
public class Bids {

    private static final Logger log = LoggerFactory.getLogger(Bids.class);
    /** Over this many times the bid reached, it is a slip of the tongue or of the transcript. */
    private static final BigDecimal TOO_FAR = BigDecimal.valueOf(2);

    public enum Outcome { PLACED, TOO_LOW, TOO_FAR, NOT_FOR_BIDS, NOT_AVAILABLE }

    /** @param current the listing's price, whatever its type; null when it is not available */
    public record Placed(Outcome outcome, PriceType type, BigDecimal current) {
    }

    /** A customer made or changed this bid. */
    record Received(UUID bid) {
    }

    public record Amount(BigDecimal amount) {
    }

    private final JdbcClient jdbc;
    private final ListingStore listings;
    private final OfficeAlerts alerts;
    private final OutboundMessageService outbound;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public Bids(JdbcClient jdbc, ListingStore listings, OfficeAlerts alerts, OutboundMessageService outbound, ApplicationEventPublisher events,
                PlatformTransactionManager tm) {
        this.events = events;
        this.jdbc = jdbc;
        this.listings = listings;
        this.alerts = alerts;
        this.outbound = outbound;
        this.tx = new TransactionTemplate(tm);
    }

    /** What the model is told about a bid. Never the owner's الحد: only the office sees it. */
    public static ObjectNode forAgent(ObjectMapper json, Bids.Placed p) {
        ObjectNode out = json.createObjectNode().put("recorded", p.outcome() == Bids.Outcome.PLACED);
        if (p.current() != null) out.put("current_price_sar", p.current());
        return out.put("note", switch (p.outcome()) {
            case PLACED -> "سُجلت سومته وتنتظر قرار المكتب، ولم تُقبل بعد. قل له إن المكتب يشوفها ويوصله الرد هنا.";
            case TOO_LOW -> "لم تُسجل: السوم الحالي أعلى منها أو يساويها. قل له السوم الحالي واسأله هل يزيد.";
            case TOO_FAR -> "لم تُسجل: المبلغ بعيد جداً عن السوم الحالي. تأكد منه من المبلغ الذي يقصده.";
            case NOT_FOR_BIDS -> p.type() == PriceType.FINAL
                    ? "لم تُسجل: السعر هو حد المالك وليس على السوم. قل له ذلك، وإذا أصر على مبلغ أقل فاستدع handoff_to_marketer."
                    : "لم تُسجل: العقار بسعر محدد وليس على السوم. هذا تفاوض: استدع handoff_to_marketer.";
            case NOT_AVAILABLE -> "لم تُسجل: العقار لم يعد متاحاً. ابحث له عن مشابه.";
        });
    }

    /** Whether an amount is a bid over the one reached. */
    public static Outcome judge(BigDecimal amount, BigDecimal reached) {
        return amount.compareTo(reached) <= 0 ? Outcome.TOO_LOW : amount.compareTo(reached.multiply(TOO_FAR)) > 0 ? Outcome.TOO_FAR : Outcome.PLACED;
    }

    /** Writes down a customer's bid for the office to decide. A second one from them replaces the first. */
    public Placed place(UUID office, UUID conversation, UUID listing, BigDecimal amount, String customer) {
        ListingStore.Listing l = listings.find(listing).filter(ListingStore.Listing::available).orElse(null);
        if (l == null) return new Placed(Outcome.NOT_AVAILABLE, null, null);
        PriceType type = l.pricing();
        if (type != PriceType.BID) return new Placed(Outcome.NOT_FOR_BIDS, type, l.price());
        Outcome o = judge(amount, l.price());
        if (o != Outcome.PLACED) return new Placed(o, type, l.price());
        jdbc.sql("""
                        insert into listing_bids (office_id, listing_id, conversation_id, amount) values (?, ?, ?, ?)
                        on conflict (listing_id, conversation_id) where status = 'PENDING' do update set amount = excluded.amount, created_at = now()""")
                .params(office, listing, conversation, amount).update();
        jdbc.sql("select id from listing_bids where listing_id = ? and conversation_id = ? and status = 'PENDING'").params(listing, conversation)
                .query(UUID.class).optional().ifPresent(id -> events.publishEvent(new Received(id)));
        boolean reached = l.limitPrice() != null && amount.compareTo(l.limitPrice()) >= 0;
        alerts.raise(office, "BID", listing, "سومة جديدة على «" + l.title() + "»: " + Money.riyals(amount) + " من " + customer
                + (reached ? "، ووصلت الحد" : "، والسوم الحالي " + Money.riyals(l.price())), "bid-" + listing + "-" + conversation + "-" + amount.toBigInteger());
        return new Placed(Outcome.PLACED, type, l.price());
    }

    /** Bids waiting for the office, highest first in each listing. */
    public List<Map<String, Object>> pending() {
        return jdbc.sql("""
                        select b.id, b.listing_id, b.conversation_id, coalesce(nullif(trim(d.customer_name), ''), nullif(trim(k.profile_name), '')), b.amount, b.created_at,
                               l.limit_price is not null and b.amount >= l.limit_price, b.owner_asked_at, b.owner_answer, b.owner_price, l.owner_phone is not null
                        from listing_bids b join listings l on l.id = b.listing_id
                        join conversations c on c.id = b.conversation_id join contacts k on k.id = c.contact_id
                        left join leads d on d.conversation_id = b.conversation_id
                        where b.status = 'PENDING' order by b.listing_id, b.amount desc limit 200""")
                .query((rs, n) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject(1, UUID.class));
                    m.put("listingId", rs.getObject(2, UUID.class));
                    m.put("conversationId", rs.getObject(3, UUID.class));
                    m.put("customer", rs.getString(4));
                    m.put("amount", rs.getBigDecimal(5));
                    m.put("at", rs.getTimestamp(6).toInstant().toString());
                    m.put("reachesLimit", rs.getBoolean(7));
                    m.put("ownerAskedAt", rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant().toString());
                    m.put("ownerAnswer", rs.getString(9));
                    m.put("ownerPrice", rs.getBigDecimal(10));
                    m.put("hasOwner", rs.getBoolean(11));
                    return m;
                }).list();
    }

    /** Makes it the bid reached, closes the ones it beats, and tells the customer if WhatsApp still allows a message. */
    public Map<String, Object> accept(UUID id) {
        record Bid(UUID listing, UUID conversation, BigDecimal amount) {
        }
        Bid b = tx.execute(s -> {
            Bid x = jdbc.sql("select listing_id, conversation_id, amount from listing_bids where id = ? and status = 'PENDING' for update").param(id)
                    .query((rs, n) -> new Bid(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBigDecimal(3))).optional()
                    .orElseThrow(() -> ApiException.conflict("bid_closed", "هذي السومة انتهت من قبل"));
            raise(x.listing(), x.amount());
            jdbc.sql("update listing_bids set status = 'ACCEPTED', decided_at = now() where id = ?").param(id).update();
            return x;
        });
        ListingStore.Listing l = listings.find(b.listing()).orElseThrow();
        boolean told = false;
        try {
            outbound.sendText(b.conversation(), "أبشر، اعتمد المكتب سومتك على " + l.title() + " في " + l.district() + ": " + Money.riyals(b.amount()), Sender.AGENT);
            told = true;
        } catch (RuntimeException e) {
            log.info("Bid {} accepted, customer not told: {}", id, e.getMessage());
        }
        return Map.of("price", l.price(), "told", told);
    }

    public Map<String, Object> reject(UUID id) {
        jdbc.sql("update listing_bids set status = 'REJECTED', decided_at = now() where id = ? and status = 'PENDING'").param(id).update();
        return Map.of("status", "REJECTED");
    }

    /** A bid the office got by phone or in person. */
    public Map<String, Object> update(UUID id, Amount a) {
        if (a == null || a.amount() == null || a.amount().signum() <= 0) throw ApiException.badRequest("bad_amount", "اكتب مبلغ السومة");
        tx.executeWithoutResult(s -> raise(id, a.amount()));
        return Map.of("price", a.amount());
    }

    /** The one place the bid reached goes up. The row it updates is held, so of two at once the lower one is refused. */
    private void raise(UUID listing, BigDecimal amount) {
        int done = jdbc.sql("update listings set price = ?, updated_at = now() where id = ? and price_type = 'BID' and price < ?")
                .params(amount, listing, amount).update();
        if (done == 0) throw ApiException.conflict("bid_low", "السوم الحالي أعلى من هذا المبلغ، أو العقار ما هو على السوم");
        jdbc.sql("update listing_bids set status = 'OUTBID', decided_at = now() where listing_id = ? and status = 'PENDING' and amount < ?")
                .params(listing, amount).update();
    }
}
