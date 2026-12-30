package sa.waslah.agent.listing;

import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import sa.waslah.agent.whatsapp.WaAccounts;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** Photos people send on WhatsApp, fetched from Meta (it keeps them for some days) and checked like an uploaded one. */
@Component
class ChatPhotos {

    private static final Logger log = LoggerFactory.getLogger(ChatPhotos.class);

    /** @param account the office's number it was sent to */
    record Shot(UUID message, String media, UUID account) {
    }

    private final WaAccounts accounts;
    private final WhatsAppClient whatsapp;

    ChatPhotos(WaAccounts accounts, WhatsAppClient whatsapp) {
        this.accounts = accounts;
        this.whatsapp = whatsapp;
    }

    /** Whether the number it came to is still linked: without it nothing can be fetched, now or later. */
    boolean reachable(Shot s) {
        return s.account() != null && accounts.byId(s.account()).isPresent();
    }

    /** Empty when Meta did not give it, or it is not a photo a listing takes. */
    Optional<WhatsAppClient.Media> fetch(Shot s) {
        try {
            WaAccounts.Account a = accounts.byId(s.account()).orElseThrow();
            WhatsAppClient.Media m = whatsapp.downloadMedia(accounts.credentials(a), s.media());
            String type = m.contentType().split(";")[0].trim();
            return ListingController.PHOTO_TYPES.contains(type) && m.bytes().length <= ListingController.MAX_PHOTO_BYTES
                    ? Optional.of(new WhatsAppClient.Media(m.bytes(), type)) : Optional.empty();
        } catch (RuntimeException e) {
            log.warn("Photo not fetched: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
