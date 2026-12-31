package sa.waslah.agent.listing;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.common.ClientIp;

/** The web address of {@link ListingLinks}. */
@RestController
class ListingLinksController {

    private final ListingLinks listingLinks;

    ListingLinksController(ListingLinks listingLinks) {
        this.listingLinks = listingLinks;
    }

    @PostMapping("/api/listings/{id}/link")
    Map<String, Object> link(@PathVariable UUID id) {
        return listingLinks.link(id);
    }

    @GetMapping("/api/public/p/{code}")
    Map<String, Object> page(@PathVariable String code, @RequestParam(required = false) String lang) {
        return listingLinks.page(code, lang);
    }

    @GetMapping("/api/public/p/{code}/photos/{photo}")
    ResponseEntity<byte[]> photo(@PathVariable String code, @PathVariable UUID photo) {
        ListingStore.Photo p = listingLinks.photo(code, photo);
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic())
                .contentType(MediaType.parseMediaType(p.contentType())).body(p.bytes());
    }

    @PostMapping("/api/public/p/{code}/view")
    ResponseEntity<Void> view(@PathVariable String code, @RequestParam(required = false) String from, HttpServletRequest http) {
        listingLinks.view(code, from, visitor(http));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/public/p/{code}/whatsapp")
    ResponseEntity<Void> whatsapp(@PathVariable String code, @RequestParam(required = false) String s, @RequestParam(required = false) String lang, HttpServletRequest http) {
        return to(listingLinks.whatsapp(code, s, visitor(http), lang));
    }

    @GetMapping("/api/public/p/{code}/gone")
    Map<String, Object> goneInfo(@PathVariable String code) {
        return listingLinks.goneInfo(code);
    }

    @GetMapping("/api/public/p/{code}/similar")
    ResponseEntity<Void> similar(@PathVariable String code) {
        return to(listingLinks.similar(code));
    }

    static String visitor(HttpServletRequest http) {
        return ClientIp.hash(http, "page");
    }

    private static ResponseEntity<Void> to(URI address) {
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore()).location(address).build();
    }
}
