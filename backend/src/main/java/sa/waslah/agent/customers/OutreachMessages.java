package sa.waslah.agent.customers;

import java.math.BigDecimal;
import java.util.List;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.PriceType;
import sa.waslah.agent.whatsapp.WaTemplates;
import sa.waslah.agent.whatsapp.WhatsAppSender;

/** The words of every message the office starts, as text and as the template Meta approved. */
final class OutreachMessages {

    private OutreachMessages() {
    }

    static WhatsAppSender.Message newListing(ListingStore.Listing l, String fullName) {
        String name = firstName(fullName);
        PriceType type = l.pricing();
        String money = Money.riyals(l.price()), what = "، وصلنا عقار قد يناسب طلبك: " + l.title() + " في " + l.district();
        StringBuilder text = new StringBuilder("أهلاً").append(name == null ? "" : " " + name).append(what).append(" ").append(type.phrase(money));
        if (l.areaSqm() != null) text.append("، المساحة ").append(l.areaSqm().stripTrailingZeros().toPlainString()).append(" م²");
        if (l.rooms() != null) text.append("، ").append(l.rooms()).append(" غرف");
        text.append(". تحب أرسل لك الصور والموقع، أو أحجز لك موعد معاينة؟");
        String price = type.amount(money), to = orDear(name); // the template Meta approved says «بسعر» itself
        return new WhatsAppSender.Message(text.toString(), WaTemplates.Kind.NEW_LISTING, List.of(to, l.title(), l.district(), price),
                "أهلاً " + to + what + " بسعر " + price + ".");
    }

    static WhatsAppSender.Message priceDrop(ListingStore.Listing l, BigDecimal was, String name) {
        String to = orDear(firstName(name)), before = Money.riyals(was), now = Money.riyals(l.price());
        String text = "أهلاً " + to + "، نزل سعر " + l.title() + " في " + l.district() + " من " + before + " إلى " + now;
        return new WhatsAppSender.Message(text + ". تحب أحجز لك معاينة؟", WaTemplates.Kind.PRICE_DROP, List.of(to, l.title(), l.district(), before, now), text);
    }

    static WhatsAppSender.Message checkIn(Matching.Candidate c) {
        String to = orDear(firstName(c.name())), need = need(c);
        return new WhatsAppSender.Message(null, WaTemplates.Kind.CHECKIN, List.of(to, need), "أهلاً " + to + "، ما زلت تبحث عن " + need + "؟ (متابعة تلقائية)");
    }

    private static String firstName(String name) {
        return name == null ? null : name.split("\\s+")[0];
    }

    private static String orDear(String firstName) {
        return firstName == null ? "عميلنا العزيز" : firstName;
    }

    /** «فيلا للشراء في النرجس». */
    static String need(Matching.Candidate c) {
        String first = c.districts() == null ? "" : c.districts().split("[،,;/]")[0].trim();
        return c.type() + " " + c.purpose().looking + (first.isEmpty() ? "" : " في " + first);
    }
}
