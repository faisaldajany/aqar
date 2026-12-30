package sa.waslah.agent.listing;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link Installments}. */
@RestController
class InstallmentsController {

    private final Installments installments;

    InstallmentsController(Installments installments) {
        this.installments = installments;
    }

    @GetMapping("/api/installments")
    Map<String, Object> get() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("terms", installments.forPage().orElse(null));
        out.put("example", installments.forPage().map(installments::example).orElse(null));
        return out;
    }

    @PutMapping("/api/installments")
    Map<String, Object> set(@RequestBody Installments.Terms t) {
        installments.set(t);
        return get();
    }

    @DeleteMapping("/api/installments")
    Map<String, Object> stop() {
        installments.set(null);
        return get();
    }
}
