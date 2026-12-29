package sa.waslah.agent.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.tenant.TenantContext;

/** Which form of a message goes out, and that one that cannot is an answer, not an exception that stops the ones after it. */
class WhatsAppSenderTest extends IntegrationTest {

    static final WhatsAppSender.Message M = new WhatsAppSender.Message("نص", WaTemplates.Kind.REMINDER, List.of("سعد", "فيلا", "اليوم"), "قالب");

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WhatsAppSender sender;
    @Autowired JdbcClient jdbc;

    UUID office;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب", "12345678", "مالك", tag + "@send.sa", "password123")).officeId();
        TenantContext.run(office, () -> signup.complete(new EmbeddedSignupService.Request(null, null, "PN-S-" + tag, true)));
    }

    UUID chat(String lastInbound) {
        return TenantContext.call(office, () -> {
            UUID k = jdbc.sql("insert into contacts (office_id, wa_id) values (?, ?) returning id")
                    .params(office, "96655" + (1000000 + (int) (Math.random() * 8999999))).query(UUID.class).single();
            return jdbc.sql("insert into conversations (id, office_id, contact_id, wa_account_id, last_inbound_at) values (gen_random_uuid(), ?, ?, "
                    + "(select id from wa_accounts limit 1), " + lastInbound + ") returning id").params(office, k).query(UUID.class).single();
        });
    }

    WhatsAppSender.Sent send(UUID chat) {
        return TenantContext.call(office, () -> sender.toCustomer(chat, M));
    }

    @Test
    void aTextWithinTheDayAndTheTemplateAfterIt() {
        assertThat(send(chat("now() - interval '1 hour'"))).isEqualTo(new WhatsAppSender.Sent("TEXT", null, null));
        WhatsAppSender.Sent late = send(chat("now() - interval '3 days'"));
        assertThat(late.via()).isEqualTo("TEMPLATE");
        assertThat(late.ok() || late.error().contains("تذكير الموعد")).as("sent, or says which template Meta has not approved: %s", late).isTrue();
    }

    @Test
    void aNumberThatIsGoneIsAReasonNotAnException() {
        UUID open = chat("now() - interval '1 hour'"), late = chat("now() - interval '3 days'");
        TenantContext.run(office, () -> jdbc.sql("update wa_accounts set disconnected_at = now()").update());
        assertThat(send(open).ok()).isFalse();
        assertThat(send(late).ok()).isFalse();
        assertThat(send(UUID.randomUUID()).ok()).isFalse();
    }
}
