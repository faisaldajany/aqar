package sa.waslah.agent.report;

import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link OwnerPages}. */
@RestController
class OwnerPagesController {

    private final OwnerPages ownerPages;

    OwnerPagesController(OwnerPages ownerPages) {
        this.ownerPages = ownerPages;
    }

    @PostMapping("/api/listings/{id}/owner/link")
    Map<String, Object> link(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean renew) {
        return ownerPages.link(id, renew);
    }

    @GetMapping("/api/public/o/{code}")
    ResponseEntity<Map<String, Object>> page(@PathVariable String code) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ownerPages.page(code));
    }
}
