package sa.waslah.agent.admin;

import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link ReplyReviews}. */
@RestController
class OpsReviewController {

    private final ReplyReviews replyReviews;

    OpsReviewController(ReplyReviews replyReviews) {
        this.replyReviews = replyReviews;
    }

    @GetMapping("/api/ops/reviews")
    Map<String, Object> list(@RequestParam(required = false) UUID officeId,
                             @RequestParam(required = false) String from,
                             @RequestParam(required = false) String to) {
        return replyReviews.list(officeId, from, to);
    }

    @PostMapping("/api/ops/reviews/run")
    Map<String, Object> run(@RequestBody ReplyReviews.RunRequest r) {
        return replyReviews.run(r);
    }

    @GetMapping("/api/ops/offices/{officeId}/conversations/{id}")
    Map<String, Object> conversation(@PathVariable UUID officeId, @PathVariable UUID id) {
        return replyReviews.conversation(officeId, id);
    }

    @GetMapping("/api/ops/export")
    ResponseEntity<byte[]> export(@RequestParam(required = false) UUID officeId,
                                  @RequestParam(required = false) String from,
                                  @RequestParam(required = false) String to,
                                  @RequestParam(defaultValue = "csv") String format) {
        return replyReviews.export(officeId, from, to, format).response();
    }
}
