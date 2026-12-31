package sa.waslah.agent.listing;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Names}. */
@RestController
class NamesController {

    record Correction(String source, String words) {
    }

    private final Names names;

    NamesController(Names names) {
        this.names = names;
    }

    @GetMapping("/api/names/{lang}")
    Names.Known known(@PathVariable String lang) {
        return names.known(lang);
    }

    @PostMapping("/api/names/{lang}")
    Names.Known more(@PathVariable String lang) {
        return names.more(lang);
    }

    @PutMapping("/api/names/{lang}")
    Names.Known set(@PathVariable String lang, @RequestBody Correction c) {
        return names.set(lang, c.source(), c.words());
    }
}
