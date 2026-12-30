package sa.waslah.agent.listing;

import java.util.concurrent.TimeUnit;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** A stored picture. One never changes under its id, so the browser keeps it and it is read from the database once, not on every visit. */
final class PhotoResponse {

    private PhotoResponse() {
    }

    static ResponseEntity<byte[]> of(ListingStore.Photo p) {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(30, TimeUnit.DAYS).cachePrivate().immutable())
                .contentType(MediaType.parseMediaType(p.contentType())).body(p.bytes());
    }
}
