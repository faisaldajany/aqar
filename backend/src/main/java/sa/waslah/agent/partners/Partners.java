package sa.waslah.agent.partners;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.listing.ListingLinks;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.tenant.TenantContext;

/**
 * Offices working together: one has the property, the other has the customer, and they split the commission. The Real
 * Estate Brokerage Law lets a broker contract with another over a property unless its contract with the owner says
 * otherwise, so an office states that before it shares one. Hidaa introduces the two and keeps what they agreed; the
 * contract between them, and the money, stay theirs. No customer's name or number passes from one to the other.
 */
@Service
public class Partners {

    private static final int MOST_WAITING = 20, NOTE = 300;

    record Share(int percent, boolean ownerAllows) {
    }

    record Ask(UUID listingId, String note) {
    }

    /**
     * @param incoming it is for this office's property
     * @param whatsapp the other office's number, and {@code url} the property's page: once they agreed
     */
    record Seen(UUID id, boolean incoming, String office, String falLicense, String whatsapp, String url, UUID listingId, String title, String district,
                int sharePercent, int customers, String note, RequestStatus status, Instant createdAt) {
    }

    record Page(List<SharedListings.Shared> mine, List<SharedListings.Offered> offered, List<Seen> requests) {
    }

    private final SharedListings shared;
    private final PartnerRequests requests;
    private final PartnerOffices offices;
    private final ListingStore listings;
    private final ListingLinks links;
    private final OfficeAlerts alerts;
    private final PlanLimits plans;

    Partners(SharedListings shared, PartnerRequests requests, PartnerOffices offices, ListingStore listings, ListingLinks links, OfficeAlerts alerts,
             PlanLimits plans) {
        this.shared = shared;
        this.requests = requests;
        this.offices = offices;
        this.listings = listings;
        this.links = links;
        this.alerts = alerts;
        this.plans = plans;
    }

    Page page() {
        boolean takesPart = plans.has(PlanLimits.Feature.PARTNERS);
        return new Page(shared.mine(), takesPart ? shared.offered() : List.of(), requests.all().stream().map(this::seen).toList());
    }

    Page share(UUID listing, Share s) {
        plans.require(PlanLimits.Feature.PARTNERS);
        if (!s.ownerAllows()) throw ApiException.badRequest("owner", "أكد أن عقدك مع المالك ما يمنع التعاون مع مكتب ثاني");
        if (s.percent() < 5 || s.percent() > 90) throw ApiException.badRequest("percent", "نصيب المكتب الثاني من 5٪ إلى 90٪");
        if (listings.find(listing).filter(ListingStore.Listing::available).isEmpty()) {
            throw ApiException.conflict("not_active", "شارك عقار معروض وترخيصه ساري");
        }
        shared.share(listing, s.percent());
        return page();
    }

    Page unshare(UUID listing) {
        shared.unshare(listing);
        return page();
    }

    /** «عندي عميل لعقارك». */
    Page ask(Ask a) {
        plans.require(PlanLimits.Feature.PARTNERS);
        SharedListings.Shared s = a.listingId() == null ? null : shared.offered(a.listingId()).orElse(null);
        if (s == null) throw ApiException.notFound("not_offered", "العقار ما عاد معروض للتعاون");
        if (requests.waiting() >= MOST_WAITING) throw ApiException.conflict("too_many", "عندك " + MOST_WAITING + " طلب ينتظر رد، انتظر ردهم أول");
        String note = a.note() == null || a.note().isBlank() ? null : a.note().trim().substring(0, Math.min(NOTE, a.note().trim().length()));
        UUID id = requests.ask(s, shared.suits(s), note).orElseThrow(() -> ApiException.conflict("asked", "طلبت التعاون على هذا العقار من قبل"));
        String me = offices.of(TenantContext.require()).name();
        tell(s.officeId(), id, me + " عنده عميل لعقارك «" + s.title() + "» ويبي يتعاون معك", "ask");
        return page();
    }

    /** The owner of the property answers. */
    Page answer(UUID id, boolean yes) {
        PartnerRequests.Request r = require(id);
        if (!r.office().equals(TenantContext.require())) throw ApiException.notFound("no_request", "الطلب غير موجود");
        if (!requests.move(id, RequestStatus.PENDING, yes ? RequestStatus.ACCEPTED : RequestStatus.REJECTED)) {
            throw ApiException.conflict("answered", "رديت على هذا الطلب من قبل");
        }
        String me = offices.of(TenantContext.require()).name();
        tell(r.asking(), id, yes ? me + " وافق يتعاون معك على «" + r.title() + "». رقمه في صفحة التعاون" : me + " اعتذر عن التعاون على «" + r.title() + "»", "answer");
        return page();
    }

    /** Done or given up, by either of them. */
    Page close(UUID id) {
        if (!requests.move(require(id).id(), RequestStatus.ACCEPTED, RequestStatus.CLOSED)) throw ApiException.conflict("not_open", "الطلب ما هو مفتوح");
        return page();
    }

    private Seen seen(PartnerRequests.Request r) {
        boolean incoming = r.office().equals(TenantContext.require()), agreed = r.status() == RequestStatus.ACCEPTED;
        PartnerOffices.Office other = offices.of(incoming ? r.asking() : r.office());
        String url = !agreed || r.listing() == null ? null : TenantContext.call(r.office(), () -> links.address(r.listing()).orElse(null));
        return new Seen(r.id(), incoming, other.name(), other.falLicense(), agreed ? other.whatsapp() : null, url, r.listing(), r.title(), r.district(),
                r.sharePercent(), r.customers(), r.note(), r.status(), r.createdAt());
    }

    private PartnerRequests.Request require(UUID id) {
        return requests.find(id).orElseThrow(() -> ApiException.notFound("no_request", "الطلب غير موجود"));
    }

    private void tell(UUID office, UUID request, String words, String what) {
        TenantContext.run(office, () -> alerts.raise(office, "PARTNER", request, words, "partner-" + what + "-" + request));
    }
}
