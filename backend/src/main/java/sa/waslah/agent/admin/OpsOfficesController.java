package sa.waslah.agent.admin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;

/** The web address of {@link OfficeAdmin}. */
@RestController
class OpsOfficesController {

    private final OfficeOverview officeOverview;
    private final OfficeAdmin officeAdmin;

    OpsOfficesController(OfficeOverview officeOverview, OfficeAdmin officeAdmin) {
        this.officeOverview = officeOverview;
        this.officeAdmin = officeAdmin;
    }

    @GetMapping("/api/ops/overview")
    Map<String, Object> overview() {
        return officeOverview.overview();
    }

    @GetMapping({"/api/ops/offices", "/admin/offices"})
    List<Map<String, Object>> offices() {
        return officeOverview.offices();
    }

    @GetMapping("/api/ops/offices/{id}")
    Map<String, Object> office(@PathVariable UUID id) {
        return officeOverview.office(id);
    }

    @PostMapping("/api/ops/offices/{id}/delete")
    Map<String, Object> delete(@PathVariable UUID id, @RequestBody(required = false) OfficeAdmin.DeleteOffice d) {
        return officeAdmin.delete(id, d);
    }

    @PostMapping("/api/ops/offices/{id}/whatsapp/manual")
    EmbeddedSignupService.Result linkNumber(@PathVariable UUID id, @RequestBody OfficeAdmin.ManualNumber m) {
        return officeAdmin.linkNumber(id, m);
    }

    @PostMapping("/api/ops/offices/{id}/whatsapp/{phoneNumberId}/disconnect")
    Map<String, Object> freeNumber(@PathVariable UUID id, @PathVariable String phoneNumberId) {
        return officeAdmin.freeNumber(id, phoneNumberId);
    }

    @PostMapping({"/api/ops/offices/{id}/fal", "/admin/offices/{id}/fal"})
    Map<String, Object> fal(@PathVariable UUID id, @RequestBody OfficeAdmin.FalDecision d) {
        return officeAdmin.fal(id, d);
    }

    @PostMapping("/api/ops/offices/{id}/trial")
    Map<String, Object> extendTrial(@PathVariable UUID id, @RequestBody OfficeAdmin.Days d) {
        return officeAdmin.extendTrial(id, d);
    }

    @PostMapping("/api/ops/offices/{id}/comp")
    Map<String, Object> comp(@PathVariable UUID id, @RequestBody OfficeAdmin.Comp c) {
        return officeAdmin.comp(id, c);
    }

    @PostMapping("/api/ops/offices/{id}/plan")
    Map<String, Object> changePlan(@PathVariable UUID id, @RequestBody OfficeAdmin.PlanChange p) {
        return officeAdmin.changePlan(id, p);
    }

    @PostMapping("/api/ops/offices/{id}/suspend")
    Map<String, Object> suspend(@PathVariable UUID id, @RequestBody(required = false) OfficeAdmin.Reason r) {
        return officeAdmin.suspend(id, r);
    }

    @PostMapping("/api/ops/offices/{id}/reactivate")
    Map<String, Object> reactivate(@PathVariable UUID id) {
        return officeAdmin.reactivate(id);
    }

    @PostMapping("/api/ops/offices/{id}/templates/sync")
    Map<String, Object> syncTemplates(@PathVariable UUID id) {
        return officeAdmin.syncTemplates(id);
    }
}
