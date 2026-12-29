package sa.waslah.agent.settings;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.listing.MarketerStore;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.WaAccounts;
import sa.waslah.agent.whatsapp.WaTemplates;

/** The office's WhatsApp numbers: what each is called, whose it is, which one is the main one, and disconnecting one. */
@RestController
@RequestMapping("/api/whatsapp/numbers")
public class WaNumbersController {

    public record Details(String label, UUID marketerId) {
    }

    private final WaAccounts accounts;
    private final EmbeddedSignupService signup;
    private final PlanLimits plans;
    private final MarketerStore marketers;
    private final TransactionTemplate tx;

    public WaNumbersController(WaAccounts accounts, EmbeddedSignupService signup, PlanLimits plans, MarketerStore marketers,
                               TransactionTemplate tx) {
        this.accounts = accounts;
        this.signup = signup;
        this.plans = plans;
        this.marketers = marketers;
        this.tx = tx;
    }

    @GetMapping
    Map<String, Object> list() {
        List<WaAccounts.Number> numbers = accounts.numbers();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("limit", plans.access().plan().whatsappNumbers);
        out.put("planName", plans.access().plan().arabicName);
        out.put("templatesTotal", WaTemplates.Kind.values().length);
        out.put("numbers", numbers);
        return out;
    }

    @PutMapping("/{id}")
    Map<String, Object> describe(@PathVariable UUID id, @RequestBody Details d) {
        require(id);
        String label = d.label() == null || d.label().isBlank() ? null : d.label().trim();
        if (label != null && label.length() > 40) throw ApiException.badRequest("bad_label", "اسم الرقم: 40 حرفا على الأكثر");
        if (d.marketerId() != null && marketers.find(d.marketerId()).filter(MarketerStore.Marketer::active).isEmpty()) {
            throw ApiException.notFound("no_marketer", "المسوق غير موجود");
        }
        accounts.describe(id, label, d.marketerId());
        return list();
    }

    @PostMapping("/{id}/main")
    Map<String, Object> main(@PathVariable UUID id) {
        require(id);
        tx.executeWithoutResult(s -> accounts.makeMain(id));
        return list();
    }

    @DeleteMapping("/{id}")
    Map<String, Object> disconnect(@PathVariable UUID id) {
        signup.disconnect(require(id));
        return list();
    }

    private WaAccounts.Account require(UUID id) {
        return accounts.byId(id).orElseThrow(() -> ApiException.notFound("no_number", "الرقم غير مربوط"));
    }
}
