package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.MarketerStore;

/**
 * Tools backed by the office's data, for one conversation. Runs under the office's tenant
 * context, so every query is limited to that office by RLS.
 */
class DbAgentTools implements AgentTools {

    private static final Logger log = LoggerFactory.getLogger(DbAgentTools.class);

    /** Alerts a marketer about a handoff. Implemented by AgentService (WhatsApp template); may do nothing. */
    interface MarketerAlert {
        void send(MarketerStore.Marketer marketer, String customerLabel, String summary);
    }

    /** Sends a listing's pin and photos to the customer. Implemented by AgentService. */
    interface CardSender {
        JsonNode send(ListingStore.Listing listing);
    }

    private final UUID officeId;
    private final UUID conversationId;
    private final String customerLabel;
    private final ObjectMapper json;
    private final JdbcClient jdbc;
    private final ListingStore listings;
    private final MarketerStore marketers;
    private final ConversationStore conversations;
    private final MarketerAlert alert;
    private final int pauseHours;

    private final List<String> licenses = new ArrayList<>();
    private boolean handedOff;

    DbAgentTools(UUID officeId, UUID conversationId, String customerLabel, ObjectMapper json, JdbcClient jdbc,
                 ListingStore listings, MarketerStore marketers, ConversationStore conversations,
                 MarketerAlert alert, int pauseHours, CardSender cards,
                 sa.waslah.agent.booking.BookingService bookings, sa.waslah.agent.booking.BookingStore bookingStore,
                 sa.waslah.agent.listing.PropertyOffers offers, sa.waslah.agent.listing.Bids bids) {
        this.offers = offers;
        this.bids = bids;
        this.bookings = bookings;
        this.bookingStore = bookingStore;
        this.officeId = officeId;
        this.conversationId = conversationId;
        this.customerLabel = customerLabel;
        this.json = json;
        this.jdbc = jdbc;
        this.listings = listings;
        this.marketers = marketers;
        this.conversations = conversations;
        this.alert = alert;
        this.pauseHours = pauseHours;
        this.cards = cards;
    }

    private final CardSender cards;
    private final sa.waslah.agent.listing.PropertyOffers offers;
    private final sa.waslah.agent.listing.Bids bids;
    private final sa.waslah.agent.booking.BookingService bookings;
    private final sa.waslah.agent.booking.BookingStore bookingStore;

    @Override
    public List<String> licensesSeen() {
        return List.copyOf(licenses);
    }

    @Override
    public boolean handedOff() {
        return handedOff;
    }

    @Override
    public JsonNode call(String name, JsonNode args) {
        try {
            return switch (name) {
                case SEARCH -> search(args);
                case SAVE_LEAD -> saveLead(args);
                case GET_SLOTS -> slots(args);
                case BOOK -> book(args);
                case CANCEL -> cancel(args);
                case SEND_CARD -> sendCard(args);
                case OFFER -> offer(args);
                case BID -> bid(args);
                case HANDOFF -> handoff(args.path("reason").asText("OTHER"), args.path("summary").asText(""), null);
                default -> error("unknown tool " + name);
            };
        } catch (RuntimeException e) {
            log.warn("Tool {} failed", name, e);
            Throwable root = e;
            while (root.getCause() != null) root = root.getCause();
            String detail = name + ": " + root.getClass().getSimpleName() + " " + String.valueOf(root.getMessage());
            errors.add(detail.length() > 300 ? detail.substring(0, 300) : detail);
            return error("tool failed");
        }
    }

    /** Internal errors from this run, for the run log only (never shown to the model or customer). */
    List<String> errors() {
        return List.copyOf(errors);
    }

    private final List<String> errors = new ArrayList<>();

    private JsonNode offer(JsonNode a) {
        List<String> missing = offers.save(officeId, conversationId, new sa.waslah.agent.listing.PropertyOffers.Details(text(a, "owner_name"),
                text(a, "purpose"), text(a, "property_type"), text(a, "district"), positive(number(a, "price"), 10), positive(number(a, "area_sqm"), 7),
                a.path("rooms").asInt(0) > 0 ? a.path("rooms").asInt() : null, text(a, "details"), text(a, "price_type")));
        if (missing == null) {
            return json.createObjectNode().put("saved", false).put("note", "لا تجمع التفاصيل. استدع handoff_to_marketer الآن واكتب في الملخص ما قاله عن عقاره، وأخبره أن المكتب يتواصل معه.");
        }
        ObjectNode out = json.createObjectNode().put("saved", true);
        ArrayNode left = out.putArray("still_missing");
        missing.forEach(left::add);
        out.put("note", missing.isEmpty() ? "اكتملت البيانات. أخبره أن المكتب يراجعها ويتواصل معه."
                : "اسأله عن أول ناقص فقط، وإذا قال لا يعرف فتجاوزه.");
        return out;
    }

    /** What fits the column; a model's slip (0, or a number with too many digits) is left out rather than failing the tool. */
    private static BigDecimal positive(BigDecimal v, int digits) {
        return v == null || v.signum() <= 0 || v.compareTo(BigDecimal.TEN.pow(digits)) >= 0 ? null : v;
    }

    private JsonNode search(JsonNode a) {
        String license = text(a, "ad_license");
        Optional<ListingStore.Listing> exact = license == null ? Optional.empty()
                : listings.byLicense(sa.waslah.agent.common.Digits.latin(license).replaceAll("\\D", ""));
        SearchPlan.Result<ListingStore.Listing> result = exact.isPresent()
                ? new SearchPlan.Result<>(SearchPlan.Match.EXACT, List.of(exact.get()), null, null) : SearchPlan.run(SearchPlan.Request.from(a), listings::search);
        List<ListingStore.Listing> found = result.listings();
        ObjectNode out = json.createObjectNode().put("count", found.size()).put("match", result.match().name());
        if (result.area() != null) out.put("area", result.area().arabicName);
        ArrayNode arr = out.putArray("listings");
        for (ListingStore.Listing l : found) {
            licenses.add(l.adLicense());
            ObjectNode o = arr.addObject();
            o.put("id", l.id().toString());
            o.put("title", l.title());
            o.put("district", l.district());
            o.put("property_type", l.propertyType());
            o.put("purpose", l.purpose());
            o.put("price_sar", l.price());
            o.put("price_type", l.priceType());
            if (l.areaSqm() != null) o.put("area_sqm", l.areaSqm());
            if (l.rooms() != null) o.put("rooms", l.rooms());
            o.put("ad_license", l.adLicense());
            o.put("license_expiry", l.licenseExpiry().toString());
            o.put("occupied", !l.vacant());
            o.put("has_location", l.hasLocation());
            o.put("photos", l.uploadedPhotos() + l.photoUrls().size());
            o.put("has_video", l.videoUrl() != null);
        }
        if (result.note() != null) {
            out.put("note", result.note());
        }
        return out;
    }

    private JsonNode bid(JsonNode a) {
        UUID id = uuid(a, "listing_id");
        if (id == null) return error("listing_id must be an id returned by search_listings");
        BigDecimal amount = positive(number(a, "amount"), 12);
        if (amount == null) return error("amount must be the bid in SAR as a full number");
        return sa.waslah.agent.listing.Bids.forAgent(json, bids.place(officeId, conversationId, id, amount, customerLabel));
    }

    private JsonNode saveLead(JsonNode a) {
        jdbc.sql("""
                insert into leads (conversation_id, office_id, customer_name, purpose, property_type, districts,
                                   budget_min, budget_max, payment, timeline, notes)
                values (:c, :o, :name, :purpose, :ptype, :districts, :bmin, :bmax, :payment, :timeline, :notes)
                on conflict (conversation_id) do update set
                    customer_name = coalesce(excluded.customer_name, leads.customer_name),
                    purpose       = coalesce(excluded.purpose, leads.purpose),
                    property_type = coalesce(excluded.property_type, leads.property_type),
                    districts     = coalesce(excluded.districts, leads.districts),
                    budget_min    = coalesce(excluded.budget_min, leads.budget_min),
                    budget_max    = coalesce(excluded.budget_max, leads.budget_max),
                    payment       = coalesce(excluded.payment, leads.payment),
                    timeline      = coalesce(excluded.timeline, leads.timeline),
                    notes         = coalesce(excluded.notes, leads.notes),
                    updated_at    = now()""")
                .param("c", conversationId).param("o", officeId)
                .param("name", text(a, "customer_name")).param("purpose", text(a, "purpose"))
                .param("ptype", text(a, "property_type")).param("districts", text(a, "districts"))
                .param("bmin", number(a, "budget_min")).param("bmax", number(a, "budget_max"))
                .param("payment", text(a, "payment")).param("timeline", text(a, "timeline"))
                .param("notes", text(a, "notes"))
                .update();
        Lead lead = lead();
        ObjectNode out = json.createObjectNode().put("saved", true);
        ArrayNode missing = out.putArray("still_unknown");
        if (lead.purpose == null) missing.add("purpose");
        if (lead.propertyType == null) missing.add("property_type");
        if (lead.districts == null) missing.add("districts");
        if (lead.budgetMax == null) missing.add("budget");
        if (lead.payment == null) missing.add("payment");
        if (lead.timeline == null) missing.add("timeline");
        return out;
    }

    private JsonNode sendCard(JsonNode a) {
        UUID id;
        try {
            id = UUID.fromString(a.path("listing_id").asText());
        } catch (IllegalArgumentException e) {
            return error("listing_id must be an id returned by search_listings");
        }
        Optional<ListingStore.Listing> l = listings.find(id);
        if (l.isEmpty() || !"ACTIVE".equals(l.get().status()) || !l.get().licenseValid(java.time.LocalDate.now())) {
            return error("listing not available");
        }
        licenses.add(l.get().adLicense());
        return cards.send(l.get());
    }

    private JsonNode slots(JsonNode a) {
        UUID id = uuid(a, "listing_id");
        if (id == null) return error("listing_id must be an id returned by search_listings");
        java.time.LocalDate date = null;
        try {
            if (a.hasNonNull("date")) date = java.time.LocalDate.parse(a.path("date").asText());
        } catch (java.time.format.DateTimeParseException ignored) {
            // treat as no date
        }
        try {
            List<sa.waslah.agent.booking.SlotEngine.Slot> free = bookings.slots(officeId, id, mode(a), date, java.time.Instant.now(), conversationId);
            ObjectNode out = json.createObjectNode().put("count", free.size());
            ArrayNode arr = out.putArray("slots");
            free.forEach(sl -> arr.addObject().put("start", sl.start().toString()).put("label", sl.label()));
            if (free.isEmpty()) out.put("note", "لا توجد مواعيد متاحة في هذه الفترة؛ اسأل العميل عن يوم آخر أو حوّله للمسوّق.");
            return out;
        } catch (sa.waslah.agent.booking.BookingService.BookingRefused e) {
            return error(e.getMessage());
        }
    }

    private JsonNode book(JsonNode a) {
        UUID id = uuid(a, "listing_id");
        if (id == null) return error("listing_id must be an id returned by search_listings");
        java.time.Instant start;
        try {
            start = java.time.Instant.parse(a.path("start").asText());
        } catch (java.time.format.DateTimeParseException e) {
            return error("start must be the exact 'start' of a slot from get_viewing_slots");
        }
        String name = text(a, "customer_name");
        try {
            sa.waslah.agent.booking.BookingService.Booked b = bookings.book(officeId, conversationId, id, start, mode(a),
                    name, java.time.Instant.now());
            ObjectNode out = json.createObjectNode().put("booking_id", b.id().toString()).put("status", b.status())
                    .put("when", b.label());
            if ("PENDING_APPROVAL".equals(b.status())) {
                out.put("next_step", "طلب الزيارة الذاتية أُرسل للمكتب؛ يصل العميل التأكيد وطريقة الدخول بعد موافقة المكتب.");
            } else {
                out.put("next_step", "وصل العميل تأكيد الموعد برسالة منفصلة؛ لا تكرر تفاصيله كاملة.");
                out.put("marketer_first_name", b.marketerFirstName());
            }
            return out;
        } catch (sa.waslah.agent.booking.BookingService.BookingRefused e) {
            return error(e.getMessage());
        }
    }

    private JsonNode cancel(JsonNode a) {
        UUID id = uuid(a, "booking_id");
        try {
            if (id == null) {
                var upcoming = bookingStore.forConversation(conversationId);
                if (upcoming.size() != 1) return error(upcoming.isEmpty() ? "لا يوجد موعد قادم" : "للعميل أكثر من موعد؛ اسأله أيها");
                id = upcoming.get(0).id();
            }
            bookings.cancelByCustomer(conversationId, id);
            return json.createObjectNode().put("cancelled", true);
        } catch (sa.waslah.agent.booking.BookingService.BookingRefused e) {
            return error(e.getMessage());
        }
    }

    private static UUID uuid(JsonNode a, String f) {
        try {
            return a.hasNonNull(f) ? UUID.fromString(a.path(f).asText()) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String mode(JsonNode a) {
        return "SELF_VISIT".equals(a.path("mode").asText()) ? "SELF_VISIT" : "WITH_MARKETER";
    }

    private JsonNode handoff(String reason, String summary, UUID listingId) {
        Lead lead = lead();
        String district = lead.districts == null ? null : lead.districts.split("[,،]")[0].trim();
        Optional<MarketerStore.Marketer> m = marketers.ofNumber(conversationId).or(() -> marketers.forDistrict(district));
        String full = (summary == null || summary.isBlank() ? "" : summary + "\n") + leadLine();
        insertHandoff(reason, full, m.map(MarketerStore.Marketer::id).orElse(null), listingId);
        conversations.pauseAgent(conversationId, ConversationStore.humanPauseUntil(Instant.now(), pauseHours));
        handedOff = true;
        m.ifPresent(x -> alert.send(x, customerLabel, full));
        return json.createObjectNode()
                .put("handed_off", true)
                .put("marketer_first_name", m.map(x -> x.name().split("\\s+")[0]).orElse(""));
    }

    private void insertHandoff(String reason, String summary, UUID marketerId, UUID listingId) {
        UUID id = jdbc.sql("""
                insert into handoffs (office_id, conversation_id, marketer_id, reason, summary, listing_id, assigned_at)
                values (?, ?, ?::uuid, ?, ?, ?::uuid, case when ?::uuid is null then null else now() end) returning id""")
                .params(officeId, conversationId, marketerId, reason, summary, listingId, marketerId)
                .query(UUID.class).single();
        // Who had it and when: marketer performance, and moving it on if nobody answers in time.
        if (marketerId != null) {
            jdbc.sql("insert into handoff_assignments (office_id, handoff_id, marketer_id) values (?, ?, ?)")
                    .params(officeId, id, marketerId).update();
        }
    }

    private record Lead(String purpose, String propertyType, String districts, BigDecimal budgetMax,
                        String payment, String timeline) {
    }

    private Lead lead() {
        return jdbc.sql("select purpose, property_type, districts, budget_max, payment, timeline from leads where conversation_id = ?")
                .param(conversationId)
                .query((rs, n) -> new Lead(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4),
                        rs.getString(5), rs.getString(6)))
                .optional()
                .orElse(new Lead(null, null, null, null, null, null));
    }

    private String leadLine() {
        Lead l = lead();
        List<String> parts = new ArrayList<>();
        if (l.purpose != null) parts.add("SALE".equals(l.purpose) ? "شراء" : "إيجار");
        if (l.propertyType != null) parts.add(l.propertyType);
        if (l.districts != null) parts.add(l.districts);
        if (l.budgetMax != null) parts.add("حتى " + l.budgetMax.stripTrailingZeros().toPlainString() + " ريال");
        if (l.payment != null) parts.add(switch (l.payment) {
            case "CASH" -> "كاش";
            case "FINANCE" -> "تمويل";
            case "INSTALLMENTS" -> "تقسيط";
            default -> "الدفع غير محدد";
        });
        if (l.timeline != null) parts.add(l.timeline);
        return parts.isEmpty() ? "لم تُجمع تفاصيل بعد" : String.join(" · ", parts);
    }

    private ObjectNode error(String message) {
        return json.createObjectNode().put("error", message);
    }

    private static String text(JsonNode a, String field) {
        String s = a.path(field).asText(null);
        return s == null || s.isBlank() || "UNKNOWN".equals(s) ? null : s.trim();
    }

    private static BigDecimal number(JsonNode a, String field) {
        JsonNode n = a.path(field);
        if (n.isNumber()) return n.decimalValue();
        if (n.isTextual()) {
            try {
                return new BigDecimal(n.asText().replaceAll("[^\\d.]", ""));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
