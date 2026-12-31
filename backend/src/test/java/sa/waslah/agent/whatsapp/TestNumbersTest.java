package sa.waslah.agent.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.tenant.TenantContext;

/** Test numbers go when Hidaa starts talking to Meta; real ones stay. */
class TestNumbersTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WaAccounts accounts;
    @Autowired TestNumbers testNumbers;

    @Test
    void onlyTestNumbersAreDisconnected() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        UUID office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@tn.sa", "password123")).officeId();
        TenantContext.run(office, () -> signup.complete(new EmbeddedSignupService.Request(null, null, "1060" + System.nanoTime(), true)));
        String real = TenantContext.call(office, () -> accounts.main().orElseThrow().phoneNumberId());

        UUID other = auth.signup(new AuthService.Signup("مكتب ب" + tag, "12345678", "مالك", tag + "@tn2.sa", "password123")).officeId();
        TenantContext.run(other, () -> signup.complete(new EmbeddedSignupService.Request(null, null, null, true)));
        assertThat(TenantContext.call(other, accounts::count)).isEqualTo(1);

        assertThat(testNumbers.disconnect()).isPositive();
        assertThat(TenantContext.call(other, accounts::count)).isZero();
        assertThat(TenantContext.call(office, () -> accounts.main().orElseThrow().phoneNumberId())).isEqualTo(real);
    }
}
