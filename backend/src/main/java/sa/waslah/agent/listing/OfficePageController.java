package sa.waslah.agent.listing;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.common.ClientIp;

/** The web address of {@link OfficePage}. */
@RestController
class OfficePageController {

    record Rename(String slug) {
    }

    private final OfficePage page;

    OfficePageController(OfficePage page) {
        this.page = page;
    }

    @GetMapping("/api/office-page")
    OfficePage.Mine mine() {
        return page.mine();
    }

    @PutMapping("/api/office-page")
    OfficePage.Mine rename(@RequestBody Rename r) {
        return page.rename(r.slug());
    }

    @GetMapping("/api/public/m/{slug}")
    OfficePage.Page page(@PathVariable String slug) {
        return page.page(slug);
    }

    @PostMapping("/api/public/m/{slug}/view")
    ResponseEntity<Void> view(@PathVariable String slug, HttpServletRequest http) {
        page.view(slug, ClientIp.hash(http, "page"));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/public/m/{slug}/whatsapp")
    ResponseEntity<Void> whatsapp(@PathVariable String slug, @RequestParam(required = false) String s, HttpServletRequest http) {
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore())
                .location(page.whatsapp(slug, s, ClientIp.hash(http, "page"))).build();
    }
}
