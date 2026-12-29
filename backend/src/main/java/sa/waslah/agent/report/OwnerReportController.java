package sa.waslah.agent.report;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** A property's owner and their weekly report (see {@link OwnerReports}). */
@RestController
public class OwnerReportController {

    public record Owner(String name, String phone, boolean weekly) {
    }

    private final OwnerReports reports;

    public OwnerReportController(OwnerReports reports) {
        this.reports = reports;
    }

    @GetMapping("/api/listings/{id}/owner")
    Map<String, Object> get(@PathVariable UUID id) {
        return reports.owner(id);
    }

    @PutMapping("/api/listings/{id}/owner")
    Map<String, Object> set(@PathVariable UUID id, @RequestBody Owner o) {
        return reports.setOwner(id, o.name(), o.phone(), o.weekly());
    }

    @PostMapping("/api/listings/{id}/owner/send")
    Map<String, Object> send(@PathVariable UUID id) {
        String error = reports.sendNow(id);
        Map<String, Object> out = new LinkedHashMap<>(reports.owner(id));
        out.put("sent", error == null);
        return out;
    }
}
