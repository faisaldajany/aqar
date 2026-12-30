package sa.waslah.agent.listing;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Shortlists}: the family's page, and what the office sees of it. */
@RestController
class ShortlistsController {

    private final Shortlists lists;

    ShortlistsController(Shortlists lists) {
        this.lists = lists;
    }

    @GetMapping("/api/public/l/{code}")
    Map<String, Object> page(@PathVariable String code) {
        return lists.page(code);
    }

    @PostMapping("/api/public/l/{code}/votes")
    Map<String, Object> vote(@PathVariable String code, @RequestBody Shortlists.Vote v, HttpServletRequest req) {
        return lists.vote(code, v, ListingLinksController.visitor(req));
    }

    @GetMapping("/api/conversations/{id}/shortlist")
    Map<String, Object> of(@PathVariable UUID id) {
        return lists.of(id);
    }
}
