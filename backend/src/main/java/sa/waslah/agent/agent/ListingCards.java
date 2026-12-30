package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.UUID;
import org.springframework.stereotype.Component;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.whatsapp.OutboundMessageService;

/** A listing in the chat: its map pin and photos. */
@Component
class ListingCards {

    private final ListingStore listings;
    private final OutboundMessageService outbound;

    ListingCards(ListingStore listings, OutboundMessageService outbound) {
        this.listings = listings;
        this.outbound = outbound;
    }

    /** Sends a listing's map pin and up to 3 photos; returns what was sent for the model. */
    JsonNode send(UUID conversationId, ListingStore.Listing l) {
        ObjectNode out = JsonNodeFactory.instance.objectNode();
        try {
            boolean pin = false;
            if (l.hasLocation()) {
                outbound.sendMedia(conversationId, "location", "موقع " + l.title() + "، حي " + l.district(),
                        "geo:" + l.latitude() + "," + l.longitude(), (cred, to) -> outbound.client().sendLocation(cred, to, l.latitude(), l.longitude(), l.title(), "حي " + l.district()));
                pin = true;
            }
            int photos = 0;
            for (ListingStore.Photo p : listings.photos(l.id(), 3)) {
                outbound.sendMedia(conversationId, "image", l.title(), "/api/listings/" + l.id() + "/photos/" + p.id(), (cred, to) ->
                        outbound.client().sendImageId(cred, to, outbound.client().uploadMedia(cred, p.bytes(), p.contentType()), null));
                photos++;
            }
            for (String url : l.photoUrls()) {
                if (photos >= 3) break;
                outbound.sendMedia(conversationId, "image", l.title(), url, (cred, to) -> outbound.client().sendImageLink(cred, to, url, null));
                photos++;
            }
            out.put("sent_location", pin);
            out.put("photos_sent", photos);
            if (l.videoUrl() != null) out.put("video_url", l.videoUrl());
            if (!pin && photos == 0 && l.videoUrl() == null) {
                out.put("note", "لا توجد صور أو موقع لهذا العقار بعد؛ اعرض على العميل أن يرسلها المسوّق.");
            } else if (!pin) {
                out.put("note", "لم يُرسل موقع: لا يوجد موقع مسجّل لهذا العقار. لا تقل للعميل إن الموقع وصله؛ اعرض أن يرسله المسوّق.");
            } else if (photos == 0) {
                out.put("note", "لم تُرسل صور: لا توجد صور لهذا العقار. لا تقل للعميل إن الصور وصلته.");
            }
        } catch (ApiException ex) {
            out.put("error", "تعذّر إرسال تفاصيل العقار");
        }
        return out;
    }
}
