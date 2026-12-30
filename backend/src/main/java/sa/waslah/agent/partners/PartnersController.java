package sa.waslah.agent.partners;

import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Partners}. */
@RestController
@RequestMapping("/api/partners")
class PartnersController {

    private final Partners partners;

    PartnersController(Partners partners) {
        this.partners = partners;
    }

    @GetMapping
    Partners.Page page() {
        return partners.page();
    }

    @PutMapping("/listings/{id}")
    Partners.Page share(@PathVariable UUID id, @RequestBody Partners.Share s) {
        return partners.share(id, s);
    }

    @DeleteMapping("/listings/{id}")
    Partners.Page unshare(@PathVariable UUID id) {
        return partners.unshare(id);
    }

    @PostMapping("/requests")
    Partners.Page ask(@RequestBody Partners.Ask a) {
        return partners.ask(a);
    }

    @PostMapping("/requests/{id}/accept")
    Partners.Page accept(@PathVariable UUID id) {
        return partners.answer(id, true);
    }

    @PostMapping("/requests/{id}/reject")
    Partners.Page reject(@PathVariable UUID id) {
        return partners.answer(id, false);
    }

    @PostMapping("/requests/{id}/close")
    Partners.Page close(@PathVariable UUID id) {
        return partners.close(id);
    }
}
