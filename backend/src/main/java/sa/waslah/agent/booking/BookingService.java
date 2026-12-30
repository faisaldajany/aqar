package sa.waslah.agent.booking;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.MarketerStore;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/**
 * Viewings: free slots, booking from the agent, office approval of self-visits, and the messages
 * the customer receives, worded by the office's own templates. Every method runs under the
 * office's tenant.
 */
@Service
public class BookingService {

    /** Why a booking cannot be made, in words the agent can relay. */
    public static class BookingRefused extends RuntimeException {
        public final String code;

        public BookingRefused(String code, String message) {
            super(message);
            this.code = code;
        }
    }

    public record Booked(UUID id, BookingStatus status, String label, String marketerFirstName) {
    }

    private final WhatsAppSender sender;
    private final BookingStore bookings;
    private final BookingSettings.Store settings;
    private final ListingStore listings;
    private final MarketerStore marketers;
    private final OfficeAlerts alerts;
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final SecureRandom random = new SecureRandom();

    public BookingService(WhatsAppSender sender, BookingStore bookings, BookingSettings.Store settings, ListingStore listings,
                          MarketerStore marketers, OfficeAlerts alerts,
                          JdbcClient jdbc, TransactionTemplate tx) {
        this.tx = tx;
        this.sender = sender;
        this.bookings = bookings;
        this.settings = settings;
        this.listings = listings;
        this.marketers = marketers;
        this.alerts = alerts;
        this.jdbc = jdbc;
    }

    // ---- slots -----------------------------------------------------------------------------

    public List<SlotEngine.Slot> slots(UUID officeId, UUID listingId, VisitMode mode, LocalDate date, Instant now) {
        return slots(officeId, listingId, mode, date, now, null);
    }

    /** @param conversationId whose marketer the slots are for, when the customer's number belongs to one */
    public List<SlotEngine.Slot> slots(UUID officeId, UUID listingId, VisitMode mode, LocalDate date, Instant now, UUID conversationId) {
        ListingStore.Listing l = listing(listingId);
        BookingSettings s = settings.get(officeId);
        boolean self = mode.self();
        if (self) checkSelfVisitAllowed(s, l, null);
        UUID marketer = self ? null : marketerFor(l, conversationId).id();
        Instant to = now.plus(Duration.ofDays(15));
        return SlotEngine.free(s, self, now, bookings.busy(marketer, l.id(), now, to), date, 7, 6);
    }

    // ---- booking from the agent ------------------------------------------------------------

    public Booked book(UUID officeId, UUID conversationId, UUID listingId, Instant start, VisitMode mode, String customerName,
                       Instant now) {
        ListingStore.Listing l = listing(listingId);
        BookingSettings s = settings.get(officeId);
        boolean self = mode.self();
        if (self) checkSelfVisitAllowed(s, l, conversationId);
        MarketerStore.Marketer m = marketerFor(l, conversationId);

        BookingStatus status = self && s.selfVisitRequiresApproval() ? BookingStatus.PENDING_APPROVAL : BookingStatus.CONFIRMED;
        BookingStore.Booking b = take(officeId, conversationId, l, s, m, start, mode, status, customerName, now);
        UUID id = b.id();
        String label = SlotEngine.label(b.startsAt(), Riyadh.today());

        if (status == BookingStatus.PENDING_APPROVAL) {
            alerts.raise(officeId, "SELF_VISIT_REQUEST", id, "طلب زيارة ذاتية لـ" + l.title() + " في " + l.district() + " — "
                    + label + ". راجع الطلب ووافق أو اعتذر.", "self-" + id);
        } else if (self) {
            EntryMethod method = EntryMethod.valueOf(l.selfVisitAccess().get(0));
            confirm(officeId, b, l, s, method, method == EntryMethod.LOCK ? newCode() : null);
        } else {
            confirm(officeId, b, l, s, null, null);
            alerts.raise(officeId, "BOOKING", id, "معاينة جديدة مع " + m.name() + ": " + l.title() + " — " + label + ".", "booking-" + id);
        }
        return new Booked(id, status, label, m.name().split("\\s+")[0]);
    }

    /** One at a time in an office, so two chats cannot both find the same hour free and take it. */
    private BookingStore.Booking take(UUID officeId, UUID conversationId, ListingStore.Listing l, BookingSettings s, MarketerStore.Marketer m,
                                      Instant start, VisitMode mode, BookingStatus status, String customerName, Instant now) {
        UUID marketer = mode.self() ? null : m.id();
        return tx.execute(t -> {
            jdbc.sql("select pg_advisory_xact_lock(hashtextextended('booking:' || ?, 0))").param(officeId.toString()).query((rs, n) -> 1).list();
            SlotEngine.Slot slot = SlotEngine.free(s, mode.self(), now, bookings.busy(marketer, l.id(), now, now.plus(Duration.ofDays(15))),
                            start.atZone(Riyadh.ZONE).toLocalDate(), 1, 100).stream().filter(x -> x.start().equals(start)).findFirst()
                    .orElseThrow(() -> new BookingRefused("slot_unavailable",
                            "هذا الموعد غير متاح. استدعِ get_viewing_slots واعرض على العميل المواعيد المتاحة."));
            if (bookings.forConversation(conversationId).stream().anyMatch(b -> b.listingId().equals(l.id()))) {
                throw new BookingRefused("already_booked", "لدى العميل موعد قائم لهذا العقار.");
            }
            UUID id = bookings.create(officeId, conversationId, l.id(), marketer, mode, slot.start(), slot.end(), status, customerName, null);
            return bookings.find(id).orElseThrow();
        });
    }

    /** Off the marketer's day, and the office is told before anyone drives there. */
    public void cancelByCustomer(UUID conversationId, UUID bookingId) {
        BookingStore.Booking b = bookings.find(bookingId)
                .filter(x -> x.conversationId().equals(conversationId))
                .orElseThrow(() -> new BookingRefused("no_booking", "لا يوجد موعد بهذا المعرّف لهذا العميل."));
        if (!b.ahead(Instant.now())) throw new BookingRefused("not_ahead", "هذا الموعد ليس قائماً؛ ربما أُلغي من قبل أو انتهى وقته.");
        bookings.setStatus(b.id(), BookingStatus.CANCELLED);
        alerts.raise(TenantContext.require(), "VIEWING_CANCELLED", conversationId, named(b) + " ألغى معاينة «" + b.listingTitle() + "» " + when(b)
                + (b.marketerName() == null ? "" : " مع " + b.marketerName()), "cancelled-" + b.id());
    }

    // ---- office actions --------------------------------------------------------------------

    public BookingStore.Booking approve(UUID officeId, UUID bookingId, EntryMethod accessMethod, String accessCode) {
        BookingStore.Booking b = require(bookingId);
        if (b.status() != BookingStatus.PENDING_APPROVAL) {
            throw ApiException.conflict("not_pending", "هذا الطلب ليس بانتظار الموافقة.");
        }
        ListingStore.Listing l = listing(b.listingId());
        EntryMethod method = accessMethod != null ? accessMethod
                : l.selfVisitAccess().isEmpty() ? null : EntryMethod.valueOf(l.selfVisitAccess().get(0));
        if (method == null) {
            throw ApiException.badRequest("no_access", "حدّد طريقة الدخول (قفل ذكي، حارس، أو استلام مفتاح).");
        }
        String code = method == EntryMethod.LOCK ? (accessCode == null || accessCode.isBlank() ? newCode() : accessCode.trim()) : null;
        confirm(officeId, b, l, settings.get(officeId), method, code);
        return require(bookingId);
    }

    public void reject(UUID officeId, UUID bookingId, String reason) {
        BookingStore.Booking b = require(bookingId);
        if (b.status() != BookingStatus.PENDING_APPROVAL) throw ApiException.conflict("not_pending", "هذا الطلب ليس بانتظار الموافقة.");
        bookings.decide(b.id(), BookingStatus.REJECTED, null, null, null);
        String text = "نعتذر، الزيارة الذاتية لـ" + b.listingTitle() + " غير متاحة في هذا الموعد"
                + (reason == null || reason.isBlank() ? "" : " (" + reason.trim() + ")")
                + ". تبي أحجز لك معاينة مع المسوّق بدلاً منها؟";
        tellOrAsk(b, text);
    }

    /** A viewing still ahead that the office calls off: the customer is told, so they do not come. */
    public void setStatus(UUID bookingId, BookingStatus status) {
        BookingStore.Booking b = require(bookingId);
        bookings.setStatus(bookingId, status);
        if (status == BookingStatus.CANCELLED && b.ahead(Instant.now())) {
            tellOrAsk(b, "نعتذر منك، انلغت معاينة " + b.listingTitle() + " " + when(b) + ". تبي أحجز لك وقت ثاني؟");
        }
    }

    /** Tells the customer, or asks the office to when WhatsApp no longer lets us. */
    private void tellOrAsk(BookingStore.Booking b, String text) {
        if (sendToCustomer(b.conversationId(), text, null, List.of())) return;
        alerts.raise(TenantContext.require(), "CANCEL_NOT_SENT", b.conversationId(), "ما وصل " + named(b) + " إن موعد «" + b.listingTitle() + "» " + when(b)
                + " ملغى، لأن آخر رسالة منه قبل أكثر من 24 ساعة. كلمه بنفسك", "cancel-not-sent-" + b.id());
    }

    private static String named(BookingStore.Booking b) {
        return b.customerName() == null || b.customerName().isBlank() ? "عميل" : b.customerName();
    }

    private static String when(BookingStore.Booking b) {
        return SlotEngine.dayLabel(b.startsAt(), Riyadh.today()) + " " + SlotEngine.time(b.startsAt().atZone(Riyadh.ZONE).toLocalTime());
    }

    /** Fills the office's template; unknown placeholders stay visible so mistakes are noticed in the preview. */
    public String preview(UUID officeId, String template, VisitMode mode) {
        Map<String, String> v = new HashMap<>();
        v.put("العميل", "أبو عبدالله");
        v.put("العقار", "فيلا درج داخلي");
        v.put("الحي", "النرجس");
        v.put("اليوم", "غداً الأحد");
        v.put("الوقت", "5:00 م");
        v.put("من", "5:00 م");
        v.put("إلى", "5:45 م");
        v.put("الموقع", "https://maps.google.com/?q=24.8521,46.6487");
        v.put("المسوق", "خالد العتيبي");
        v.put("جوال_المسوق", "0551840022");
        v.put("الرمز", "482913");
        v.put("طريقة_الدخول", mode.self() ? "رمز الدخول: 482913 (يعمل من 4:30 م إلى 6:15 م فقط)" : "");
        return fill(template, v);
    }

    // ---- internals -------------------------------------------------------------------------

    private void confirm(UUID officeId, BookingStore.Booking b, ListingStore.Listing l, BookingSettings s, EntryMethod method, String code) {
        boolean self = b.mode().self();
        LocalDate today = Riyadh.today();
        ZonedDateTime start = b.startsAt().atZone(Riyadh.ZONE);
        ZonedDateTime end = b.endsAt().atZone(Riyadh.ZONE);
        Map<String, String> v = new HashMap<>();
        v.put("العميل", b.customerName() == null || b.customerName().isBlank() ? "حياك الله" : b.customerName());
        v.put("العقار", l.title());
        v.put("الحي", l.district());
        v.put("اليوم", SlotEngine.dayLabel(b.startsAt(), today));
        v.put("الوقت", SlotEngine.time(start.toLocalTime()));
        v.put("من", SlotEngine.time(start.toLocalTime()));
        v.put("إلى", SlotEngine.time(end.toLocalTime()));
        v.put("الموقع", l.hasLocation() ? "https://maps.google.com/?q=" + l.latitude() + "," + l.longitude() : "يرسله المكتب");
        Optional<MarketerStore.Marketer> m = b.marketerId() == null ? Optional.empty() : marketers.find(b.marketerId());
        v.put("المسوق", m.map(MarketerStore.Marketer::name).orElse("المسوّق"));
        v.put("جوال_المسوق", m.map(x -> "0" + x.waPhone().substring(3)).orElse(""));
        v.put("الرمز", code == null ? "" : code);
        v.put("طريقة_الدخول", self ? accessText(l, s, method, code, start, end) : "");
        String text = fill(self ? s.templateSelf() : s.templateRep(), v).replaceAll("\n{3,}", "\n\n").trim();

        bookings.decide(b.id(), BookingStatus.CONFIRMED, method, code, text);
        boolean sent = sendToCustomer(b.conversationId(), text, WaTemplates.Kind.REMINDER,
                List.of(v.get("العميل"), l.title(), v.get("اليوم") + " " + v.get("الوقت")));
        if (!sent) {
            alerts.raise(officeId, "CONFIRMATION_NOT_SENT", b.id(),
                    "تعذّر إرسال تأكيد الموعد للعميل على واتساب (انتهت نافذة 24 ساعة ولا يوجد قالب معتمد). أبلغه يدوياً.",
                    "confirm-" + b.id());
        }
    }

    private static String accessText(ListingStore.Listing l, BookingSettings s, EntryMethod method, String code,
                                     ZonedDateTime start, ZonedDateTime end) {
        if (method == null) return "";
        return switch (method) {
            case LOCK -> "رمز الدخول: " + code + " (يعمل من " + SlotEngine.time(start.minusMinutes(s.codeWindowMinutes()).toLocalTime())
                    + " إلى " + SlotEngine.time(end.plusMinutes(s.codeWindowMinutes()).toLocalTime()) + " فقط)"
                    + (l.accessLockNote() == null ? "" : ". " + l.accessLockNote());
            case GUARD -> "عند الوصول تواصل مع: " + (l.accessGuard() == null ? "الحارس" : l.accessGuard());
            case KEY -> "استلم المفتاح " + (l.accessKeyPoint() == null ? "من المكتب" : l.accessKeyPoint())
                    + " قبل موعدك بـ15 دقيقة، وأعده بعد الزيارة.";
            default -> "";
        };
    }

    /** @param template for a customer whose 24 hours are over; null when there is none for it. Whether it went out. */
    boolean sendToCustomer(UUID conversationId, String text, WaTemplates.Kind template, List<String> params) {
        return sendToCustomer(conversationId, text, template, params, List.of());
    }

    boolean sendToCustomer(UUID conversationId, String text, WaTemplates.Kind template, List<String> params, List<String> buttons) {
        return sender.toCustomer(conversationId, new WhatsAppSender.Message(text, template, params, text, buttons)).ok();
    }

    private void checkSelfVisitAllowed(BookingSettings s, ListingStore.Listing l, UUID conversationId) {
        if (!s.selfVisitEnabled()) {
            throw new BookingRefused("self_disabled", "المكتب لا يتيح الزيارة الذاتية؛ اعرض معاينة مع المسوّق.");
        }
        if (s.selfVacantOnly() && !l.vacant()) {
            throw new BookingRefused("occupied", "العقار مسكون، فالمعاينة مع المسوّق فقط.");
        }
        if (l.selfVisitAccess().isEmpty()) {
            throw new BookingRefused("no_access", "لم يحدد المكتب طريقة دخول لهذا العقار؛ اعرض معاينة مع المسوّق.");
        }
        if (conversationId != null && s.selfQualifiedOnly()) {
            Boolean qualified = jdbc.sql("select budget_max is not null and payment is not null from leads where conversation_id = ?")
                    .param(conversationId).query(Boolean.class).optional().orElse(false);
            if (!qualified) {
                throw new BookingRefused("not_qualified", "قبل الزيارة الذاتية اسأل العميل عن ميزانيته وطريقة الدفع وسجّلها بـ save_lead.");
            }
        }
    }

    /** The listing's own marketer, else the one the customer's number belongs to, else who covers the district. */
    private MarketerStore.Marketer marketerFor(ListingStore.Listing l, UUID conversationId) {
        Optional<MarketerStore.Marketer> m = l.marketerId() != null ? marketers.find(l.marketerId()).filter(MarketerStore.Marketer::active)
                : Optional.empty();
        return m.or(() -> marketers.ofNumber(conversationId)).or(() -> marketers.forDistrict(l.district()))
                .orElseThrow(() -> new BookingRefused("no_marketer", "لا يوجد مسوّق مسجّل لدى المكتب؛ حوّل العميل للمكتب."));
    }

    private ListingStore.Listing listing(UUID id) {
        ListingStore.Listing l = listings.find(id)
                .orElseThrow(() -> new BookingRefused("no_listing", "العقار غير موجود؛ استخدم معرّفاً من search_listings."));
        if (!l.available()) {
            throw new BookingRefused("listing_unavailable", "العقار غير متاح للحجز حالياً.");
        }
        return l;
    }

    private BookingStore.Booking require(UUID id) {
        return bookings.find(id).orElseThrow(() -> ApiException.notFound("no_booking", "الموعد غير موجود."));
    }

    private String newCode() {
        return String.valueOf(100000 + random.nextInt(900000));
    }

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]+)}");

    static String fill(String template, Map<String, String> v) {
        Matcher m = PLACEHOLDER.matcher(template == null ? "" : template);
        StringBuilder b = new StringBuilder();
        while (m.find()) {
            String key = m.group(1).trim();
            m.appendReplacement(b, Matcher.quoteReplacement(v.getOrDefault(key, "{" + key + "}")));
        }
        m.appendTail(b);
        return b.toString();
    }
}
