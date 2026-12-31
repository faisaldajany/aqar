package sa.waslah.agent.whatsapp;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.config.WaslahProperties;
import sa.waslah.agent.tenant.TenantContext;

/**
 * Completes Meta Embedded Signup for the signed-in office. The portal runs FB.login with our
 * configuration id and posts back the code plus the WABA and phone number ids Meta reports.
 */
@Service
public class EmbeddedSignupService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddedSignupService.class);

    public record Request(String code, String wabaId, String phoneNumberId, boolean coexistence) {
    }

    public record Result(UUID accountId, String displayPhone, boolean coexistence) {
    }

    private final WaslahProperties props;
    private final MetaGraphClient meta;
    private final WaAccounts accounts;
    private final TransactionTemplate tx;
    private final WaTemplates templates;
    private final PlanLimits plans;

    public EmbeddedSignupService(WaslahProperties props, MetaGraphClient meta, WaAccounts accounts, TransactionTemplate tx,
                                 WaTemplates templates, PlanLimits plans) {
        this.props = props;
        this.meta = meta;
        this.accounts = accounts;
        this.tx = tx;
        this.templates = templates;
        this.plans = plans;
    }

    public Result complete(Request r) {
        UUID officeId = TenantContext.require();

        if (props.whatsapp().isMock()) {
            int already = accounts.count();
            String phoneId = blank(r.phoneNumberId())
                    ? TestNumbers.PREFIX + officeId.toString().substring(0, 8) + (already == 0 ? "" : "-" + UUID.randomUUID().toString().substring(0, 4))
                    : r.phoneNumberId();
            requireRoom(officeId, phoneId);
            String shown = "+966 50 000 000" + already % 10;
            String waba = blank(r.wabaId()) ? "mock-waba" : r.wabaId();
            UUID id = tx.execute(s -> accounts.save(officeId, waba, phoneId, shown, "مكتب تجريبي", "mock-token", true));
            provisionTemplates(id);
            return new Result(id, shown, true);
        }

        if (blank(r.code()) || blank(r.wabaId()) || blank(r.phoneNumberId())) {
            throw ApiException.badRequest("signup_incomplete", "لم تكتمل نافذة Meta. أعد المحاولة.");
        }
        requireRoom(officeId, r.phoneNumberId());
        String token = meta.exchangeCode(r.code());
        meta.subscribeApp(r.wabaId(), token);
        MetaGraphClient.PhoneInfo info = meta.phoneInfo(r.phoneNumberId(), token);

        if (!r.coexistence() && !blank(props.whatsapp().registrationPin())) {
            meta.register(r.phoneNumberId(), token, props.whatsapp().registrationPin());
        }

        UUID id = tx.execute(s -> {
            lockOffice(); // two windows finishing together cannot both take the last place in the plan
            requireRoom(officeId, r.phoneNumberId());
            return accounts.save(officeId, r.wabaId(), r.phoneNumberId(), info.displayPhone(), info.verifiedName(), token, r.coexistence());
        });
        log.info("Office {} connected WhatsApp number {} (coexistence={})", officeId, r.phoneNumberId(), r.coexistence());
        // Once the number is ours, so what Meta sends back finds its office.
        if (r.coexistence()) meta.startCoexistenceSync(r.phoneNumberId(), token);
        provisionTemplates(id);
        return new Result(id, info.displayPhone(), r.coexistence());
    }

    /**
     * The team links a number to the current office by hand, with the number's IDs and a token that can manage its
     * WhatsApp Business Account: Meta's test number while the app is in review, or a number added in WhatsApp
     * Manager. Same steps as Embedded Signup after the code exchange (subscribe the app, read the number, save, add the
     * templates), without registering the number (a test number already is).
     */
    public Result connectManually(String wabaId, String phoneNumberId, String accessToken) {
        UUID officeId = TenantContext.require();
        String waba = wabaId == null ? "" : wabaId.trim();
        String phone = phoneNumberId == null ? "" : phoneNumberId.trim();
        String token = accessToken == null ? "" : accessToken.trim();
        if (!waba.matches("\\d{5,30}")) throw ApiException.badRequest("bad_waba", "«WhatsApp Business Account ID»: أرقام فقط، من صفحة API Setup.");
        if (!phone.matches("\\d{5,30}")) throw ApiException.badRequest("bad_phone_id", "«Phone number ID»: أرقام فقط، من صفحة API Setup.");
        if (token.length() < 20 || token.contains(" ")) throw ApiException.badRequest("bad_token", "«Access token»: الصق التوكن كاملاً.");
        if (props.whatsapp().isMock()) {
            throw ApiException.conflict("wa_mock", "حداء يعمل بواتساب التجريبي (WA_MODE=mock). غيّره إلى cloud أولاً ليصل الرقم بواتساب الحقيقي.");
        }
        if (accounts.officeForPhoneNumberId(phone).isPresent()) {
            throw ApiException.conflict("number_taken", "هذا الرقم مربوط بمكتب في حداء.");
        }
        meta.subscribeApp(waba, token);
        MetaGraphClient.PhoneInfo info = meta.phoneInfo(phone, token);
        UUID id = tx.execute(s -> accounts.save(officeId, waba, phone, info.displayPhone(), info.verifiedName(), token, false));
        log.info("Office {} linked WhatsApp number {} by hand", officeId, phone);
        provisionTemplates(id);
        return new Result(id, info.displayPhone(), false);
    }

    /** A new number needs a free place in the plan. One already connected here may be connected again, which renews its token. */
    private void requireRoom(UUID officeId, String phoneNumberId) {
        UUID owner = accounts.officeForPhoneNumberId(phoneNumberId).orElse(null);
        if (officeId.equals(owner)) return;
        if (owner != null) throw ApiException.conflict("number_taken", "هذا الرقم مربوط بمكتب آخر في حداء");
        PlanLimits.Plan plan = plans.access().plan();
        if (accounts.count() >= plan.whatsappNumbers) {
            throw ApiException.conflict("number_limit", plan.whatsappNumbers == 1
                    ? "باقة " + plan.arabicName + " فيها رقم واتساب واحد. رق الباقة لتربط أكثر من رقم"
                    : "باقة " + plan.arabicName + " فيها " + plan.whatsappNumbers + " أرقام واتساب، وكلها مربوطة");
        }
    }

    private void lockOffice() {
        plans.lockOffice();
    }

    /**
     * Stops answering on a number. Its conversations stay readable. Meta stops sending us the account's messages once no
     * office has a number on it any more; if Meta refuses, nothing arrives anyway, as the number's route is gone.
     */
    public void disconnect(WaAccounts.Account a) {
        String token = props.whatsapp().isMock() ? null : accounts.credentials(a).accessToken(); // erased just below
        tx.executeWithoutResult(s -> accounts.disconnect(a));
        log.info("Office {} disconnected WhatsApp number {}", a.officeId(), a.phoneNumberId());
        if (token == null || accounts.wabaInUse(a.wabaId())) return;
        try {
            meta.unsubscribeApp(a.wabaId(), token);
        } catch (RuntimeException e) {
            log.warn("WhatsApp account {} not unsubscribed: {}", a.wabaId(), e.getMessage());
        }
    }

    /** The same by Meta's id for the number, from the team's page. Returns the number as it was shown. */
    public String disconnect(String phoneNumberId) {
        WaAccounts.Account a = accounts.byPhoneNumberId(phoneNumberId).orElseThrow(() -> ApiException.notFound("no_number", "الرقم غير مربوط"));
        String shown = accounts.numbers().stream().filter(n -> n.id().equals(a.id())).map(WaAccounts.Number::displayPhone).findFirst().orElse(phoneNumberId);
        disconnect(a);
        return shown;
    }

    /** The office's own copies of Hidaa's templates; a failure here never fails the connection (the sync job retries). */
    private void provisionTemplates(UUID accountId) {
        try {
            accounts.byId(accountId).ifPresent(templates::provision);
        } catch (RuntimeException e) {
            log.warn("Templates not provisioned for account {}: {}", accountId, e.getMessage());
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
