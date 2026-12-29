package sa.waslah.agent.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.billing.BillingService;
import sa.waslah.agent.billing.Cycle;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.conversation.ConversationStore.Sender;
import sa.waslah.agent.listing.MarketerStore;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.OutboundMessageService;
import sa.waslah.agent.whatsapp.WaAccounts;
import sa.waslah.agent.whatsapp.WebhookProcessor;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** An office with more than one WhatsApp number: the plan's limit, which number answers, whose it is, and disconnecting one. */
class SeveralNumbersTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WaNumbersController numbers;
    @Autowired WaAccounts accounts;
    @Autowired WebhookProcessor processor;
    @Autowired OutboundMessageService outbound;
    @Autowired ConversationStore conversations;
    @Autowired MarketerStore marketers;
    @Autowired BillingService billing;
    @Autowired WhatsAppClient client;
    @Autowired JdbcClient jdbc;

    static final String CUSTOMER = "966557001122";

    UUID office;
    String tag, a, b;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        a = "PN-A-" + tag;
        b = "PN-B-" + tag;
        office = office(tag);
        plan("GROWTH");
        connect(a);
    }

    UUID office(String t) {
        return auth.signup(new AuthService.Signup("مكتب " + t, "12345678", "مالك", t + "@many.sa", "password123")).officeId();
    }

    <T> T as(Supplier<T> block) {
        return TenantContext.call(office, block);
    }

    void plan(String plan) {
        TenantContext.run(office, () -> jdbc.sql("update offices set plan = ?, subscription_status = 'ACTIVE'").param(plan).update());
    }

    UUID connect(String phone) {
        return as(() -> signup.complete(new EmbeddedSignupService.Request(null, null, phone, true))).accountId();
    }

    void write(String phone, String text) throws Exception {
        write(phone, text, Instant.now().getEpochSecond());
    }

    void write(String phone, String text, long at) throws Exception {
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "contacts":[{"profile":{"name":"أبو فهد"},"wa_id":"%s"}],
                "messages":[{"from":"%s","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"%s"}}]}}]}]}"""
                .formatted(phone, CUSTOMER, CUSTOMER, UUID.randomUUID(), at, text).getBytes(StandardCharsets.UTF_8));
    }

    UUID conversation() {
        return as(() -> jdbc.sql("select id from conversations").query(UUID.class).single());
    }

    String code(Runnable r) {
        try {
            TenantContext.run(office, r);
            return null;
        } catch (ApiException e) {
            return e.code();
        }
    }

    @Test
    void thePlanSaysHowMany() {
        plan("BASIC");
        assertThat(code(() -> signup.complete(new EmbeddedSignupService.Request(null, null, b, true)))).isEqualTo("number_limit");
        // The one already connected can be connected again: it renews its token and takes no new place.
        connect(a);
        assertThat(as(accounts::count)).isEqualTo(1);

        plan("GROWTH");
        connect(b);
        assertThat(as(accounts::count)).isEqualTo(2);
        assertThat(code(() -> billing.checkout(office, PlanLimits.Plan.BASIC, Cycle.MONTHLY))).isEqualTo("too_many_numbers");
    }

    @Test
    void theFirstNumberStaysTheMainOneUntilTheOfficeChangesIt() {
        UUID second = connect(b);
        assertThat(as(accounts::main).orElseThrow().phoneNumberId()).isEqualTo(a);
        as(() -> numbers.main(second));
        assertThat(as(accounts::main).orElseThrow().phoneNumberId()).isEqualTo(b);
        assertThat(as(accounts::numbers)).extracting(WaAccounts.Number::main).containsExactly(true, false);
    }

    @Test
    void oneCustomerOnTwoNumbersIsOneConversationAnsweredFromTheLastOne() throws Exception {
        UUID second = connect(b);
        ((MockWhatsAppClient) client).reset();
        write(a, "السلام عليكم");
        write(b, "وصلكم طلبي؟");
        UUID c = conversation();
        as(() -> outbound.sendText(c, "وصل", Sender.AGENT));
        assertThat(((MockWhatsAppClient) client).sent()).extracting(MockWhatsAppClient.Sent::phoneNumberId).containsExactly(b);

        // A marketer writing from the first number's app does not move the replies back to it.
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"smb_message_echoes","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "message_echoes":[{"from":"9665","to":"%s","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"هلا"}}]}}]}]}"""
                .formatted(a, CUSTOMER, UUID.randomUUID(), Instant.now().getEpochSecond()).getBytes(StandardCharsets.UTF_8));
        assertThat(as(() -> conversations.find(c)).orElseThrow().waAccountId()).isEqualTo(second);
        // Nor does an older message that arrives late.
        write(a, "رسالة تأخرت", Instant.now().minusSeconds(3600).getEpochSecond());
        assertThat(as(() -> conversations.find(c)).orElseThrow().waAccountId()).isEqualTo(second);
        // The number that brought the customer is remembered.
        UUID first = as(() -> jdbc.sql("select first_wa_account_id from conversations").query(UUID.class).single());
        assertThat(as(() -> accounts.byId(first)).orElseThrow().phoneNumberId()).isEqualTo(a);
    }

    @Test
    void aNumberCanHaveANameAndAMarketer() throws Exception {
        UUID second = connect(b);
        UUID khalid = as(() -> marketers.insert(office, "خالد", "966551840009", List.of("الملقا")));
        as(() -> marketers.insert(office, "سارة", "966551840010", List.of("النرجس")));
        as(() -> numbers.describe(second, new WaNumbersController.Details("  فرع الشمال ", khalid)));

        write(b, "أبي فيلا في النرجس");
        UUID c = conversation();
        assertThat(as(() -> marketers.ofNumber(c)).orElseThrow().id()).isEqualTo(khalid);
        Map<String, Object> row = as(() -> conversations.list(10)).get(0);
        assertThat(row).containsEntry("numberId", second).containsEntry("numberLabel", "فرع الشمال");

        TenantContext.run(office, () -> marketers.deactivate(khalid));
        assertThat(as(() -> marketers.ofNumber(c))).as("a marketer who left gets nobody").isEmpty();
        assertThat(code(() -> numbers.describe(second, new WaNumbersController.Details(null, khalid)))).isEqualTo("no_marketer");
    }

    @Test
    void disconnectingKeepsTheChatsAndFreesTheNumber() throws Exception {
        UUID first = as(accounts::main).orElseThrow().id();
        connect(b);
        write(a, "السلام عليكم");
        UUID c = conversation();
        as(() -> numbers.disconnect(first));

        assertThat(as(accounts::main).orElseThrow().phoneNumberId()).as("the other number takes over").isEqualTo(b);
        assertThat(as(() -> conversations.messages(c, 10))).hasSize(1);
        assertThat(code(() -> outbound.sendText(c, "هلا", Sender.HUMAN))).isEqualTo("number_disconnected");
        assertThat(as(() -> jdbc.sql("select access_token_enc from wa_accounts where id = ?").param(first).query(String.class).single())).isEmpty();
        assertThat(as(() -> accounts.forTemplates(first)).orElseThrow().phoneNumberId()).isEqualTo(b);
        write(a, "رسالة بعد الفصل");
        assertThat(as(() -> conversations.messages(c, 10))).as("nothing more comes in from it").hasSize(1);

        // Connected again here, it finds its conversations.
        assertThat(connect(a)).isEqualTo(first);
        write(a, "رجعنا");
        assertThat(as(() -> conversations.messages(c, 10))).hasSize(2);
    }

    @Test
    void aFreedNumberCanGoToAnotherOffice() {
        String t2 = UUID.randomUUID().toString().substring(0, 8);
        UUID other = office(t2);
        EmbeddedSignupService.Request r = new EmbeddedSignupService.Request(null, null, a, true);
        assertThatThrownBy(() -> TenantContext.call(other, () -> signup.complete(r)))
                .isInstanceOf(ApiException.class).extracting(e -> ((ApiException) e).code()).isEqualTo("number_taken");
        as(() -> numbers.disconnect(as(accounts::main).orElseThrow().id()));
        TenantContext.call(other, () -> signup.complete(r));
        assertThat(accounts.officeForPhoneNumberId(a)).contains(other);
        assertThat(as(accounts::count)).isZero();
    }
}
