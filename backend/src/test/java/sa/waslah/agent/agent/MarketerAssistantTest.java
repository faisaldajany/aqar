package sa.waslah.agent.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.llm.Llm;
import sa.waslah.agent.llm.ScriptedLlmClient;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WebhookProcessor;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** A marketer writes to the office's number: the assistant answers, changes listings, and shows them only what is theirs. */
@TestPropertySource(properties = "waslah.agent.enabled=true")
class MarketerAssistantTest extends IntegrationTest {

    static final String KHALID = "966551840051", CUSTOMER = "966550000751";

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired Llm.Client llm;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;

    UUID office, khalid, sara, villa, saras;
    String pn;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@staff.sa", "password123")).officeId();
        pn = "PN-W-" + tag;
        TenantContext.run(office, () -> {
            signup.complete(new EmbeddedSignupService.Request(null, null, pn, true));
            khalid = marketer("خالد", KHALID, true);
            sara = marketer("سارة", "966551840052", false);
            villa = listing("فيلا في الملقا", "الملقا", "7100000001", khalid);
            saras = listing("فيلا سارة", "حطين", "7100000002", sara);
        });
        ((ScriptedLlmClient) llm).reset();
        ((MockWhatsAppClient) whatsapp).reset();
        ((MockWhatsAppClient) whatsapp).mediaType("image/jpeg");
    }

    UUID marketer(String name, String phone, boolean assistant) {
        return jdbc.sql("insert into marketers (office_id, name, wa_phone, assistant) values (?, ?, ?, ?) returning id")
                .params(office, name, phone, assistant).query(UUID.class).single();
    }

    UUID listing(String title, String district, String license, UUID marketer) {
        return jdbc.sql("""
                insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry, marketer_id)
                values (?, ?, ?, 'فيلا', 'SALE', 1900000, ?, current_date + 90, ?) returning id""")
                .params(office, title, district, license, marketer).query(UUID.class).single();
    }

    void send(String from, String type, String content) throws Exception {
        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "messages":[{"from":"%s","id":"wamid.%s","timestamp":"%d","type":"%s",%s}]}}]}]}"""
                .formatted(pn, from, UUID.randomUUID(), Instant.now().getEpochSecond(), type, content).getBytes(StandardCharsets.UTF_8));
    }

    /** What the marketer hears back. */
    String says(String text) throws Exception {
        int before = sent().size();
        send(KHALID, "text", "\"text\":{\"body\":\"" + text + "\"}");
        for (int i = 0; i < 80 && sent().size() == before; i++) Thread.sleep(100);
        assertThat(sent()).as("an answer to: " + text).hasSizeGreaterThan(before);
        return sent().get(sent().size() - 1).content();
    }

    List<MockWhatsAppClient.Sent> sent() {
        return ((MockWhatsAppClient) whatsapp).sent().stream().filter(s -> s.phoneNumberId().equals(pn)).toList();
    }

    <T> T one(String sql, Class<T> type) {
        return TenantContext.call(office, () -> jdbc.sql(sql).query(type).single());
    }

    /** What the last tool told the model. */
    String told() {
        List<Llm.Request> all = ((ScriptedLlmClient) llm).requests();
        List<Llm.Turn> turns = all.get(all.size() - 1).turns();
        return ((Llm.ToolResults) turns.get(turns.size() - 1)).results().get(0).response().toString();
    }

    @Test
    void sellsAndRepricesOnlyTheirOwn() throws Exception {
        ((ScriptedLlmClient) llm).thenCall("find_listings", "{\"words\":\"الملقا\"}")
                .thenCall("set_price", "{\"listing_id\":\"" + villa.toString().substring(0, 8) + "\",\"price\":1800000}").thenText("تم، صار سعر الفيلا 1,800,000 ريال");
        assertThat(says("نزل سعر فيلا الملقا مليون وثمانمية")).contains("1,800,000");
        assertThat(one("select price::bigint from listings where ad_license = '7100000001'", Long.class)).isEqualTo(1_800_000L);

        ((ScriptedLlmClient) llm).thenCall("set_price", "{\"listing_id\":\"" + villa.toString().substring(0, 8) + "\",\"price\":180000}").thenText("السعر بعيد عن الحالي، متأكد؟");
        says("خله 180 ألف");
        assertThat(told()).contains("error");
        assertThat(one("select price::bigint from listings where ad_license = '7100000001'", Long.class)).as("a slip of a zero").isEqualTo(1_800_000L);
        // «sure» from the model for a price nobody asked about changes nothing; for the one asked about, it does.
        ((ScriptedLlmClient) llm).thenCall("set_price", "{\"listing_id\":\"" + villa.toString().substring(0, 8) + "\",\"price\":190000,\"sure\":true}").thenText("متأكد؟");
        says("خله 190 ألف");
        assertThat(one("select price::bigint from listings where ad_license = '7100000001'", Long.class)).isEqualTo(1_800_000L);
        ((ScriptedLlmClient) llm).thenCall("set_price", "{\"listing_id\":\"" + villa.toString().substring(0, 8) + "\",\"price\":190000,\"sure\":true}").thenText("تم، صار 190,000");
        says("ايه متأكد");
        assertThat(one("select price::bigint from listings where ad_license = '7100000001'", Long.class)).isEqualTo(190_000L);

        ((ScriptedLlmClient) llm).thenCall("set_listing_status", "{\"listing_id\":\"" + villa.toString().substring(0, 8) + "\",\"status\":\"SOLD\"}").thenText("مبروك، أغلقت الفيلا");
        says("الفيلا انباعت");
        assertThat(one("select status from listings where ad_license = '7100000001'", String.class)).isEqualTo("SOLD");

        ((ScriptedLlmClient) llm).thenCall("set_listing_status", "{\"listing_id\":\"" + saras.toString().substring(0, 8) + "\",\"status\":\"SOLD\"}").thenText("ما لقيتها ضمن عقاراتك");
        says("وفيلا حطين بعد انباعت");
        assertThat(one("select status from listings where ad_license = '7100000002'", String.class)).as("another marketer's").isEqualTo("ACTIVE");

        assertThat(one("select count(*) from office_alerts where kind = 'MARKETER_CHANGE'", Integer.class)).as("the office hears of every change").isEqualTo(3);
        assertThat(one("select count(*) from agent_sessions", Integer.class)).as("none of the plan's conversations").isZero();
        assertThat(one("select origin from conversations", String.class)).isEqualTo("STAFF");
    }

    @Test
    void addsAPropertyWithItsPhotos() throws Exception {
        ((ScriptedLlmClient) llm).thenText("وش تفاصيله؟").thenText("وش تفاصيله؟").thenText("وش تفاصيله؟");
        send(KHALID, "image", "\"image\":{\"id\":\"M1\"}");
        send(KHALID, "image", "\"image\":{\"id\":\"M2\"}");
        for (int i = 0; i < 50 && sent().isEmpty(); i++) Thread.sleep(100);
        Thread.sleep(500);
        ((ScriptedLlmClient) llm).reset();

        String args = "{\"property_type\":\"شقة\",\"district\":\"النرجس\",\"purpose\":\"RENT\",\"price\":65000,\"ad_license\":\"%s\",\"license_expiry\":\"" + LocalDate.now().plusDays(60) + "\"}";
        ((ScriptedLlmClient) llm).thenCall("add_listing", args.formatted("123")).thenText("رقم الترخيص ناقص");
        says("شقة بالنرجس إيجار 65 ألف ترخيص 123");
        assertThat(told()).contains("10 أرقام");

        ((ScriptedLlmClient) llm).thenCall("add_listing", args.formatted("7100000009")).thenText("أضفت الشقة");
        says("ترخيصها 7100000009");
        assertThat(told()).contains("\"photos_added\":2").contains("/p/");
        assertThat(one("select marketer_id from listings where ad_license = '7100000009'", UUID.class)).isEqualTo(khalid);

        // The same photos are not added again.
        ((ScriptedLlmClient) llm).thenCall("add_photos", "{\"listing_id\":\"" + villa.toString().substring(0, 8) + "\"}").thenText("أرسل الصور");
        says("ضيف الصور للفيلا");
        assertThat(told()).contains("error");
    }

    @Test
    void seesOnlyTheirOwnViewings() throws Exception {
        ((ScriptedLlmClient) llm).thenText("هلا");
        send(CUSTOMER, "text", "\"text\":{\"body\":\"أبي أعاين\"}");
        for (int i = 0; i < 50 && sent().isEmpty(); i++) Thread.sleep(100);
        TenantContext.run(office, () -> {
            for (Object[] v : new Object[][] {{villa, khalid, "عميل خالد"}, {saras, sara, "عميل سارة"}}) {
                jdbc.sql("""
                        insert into bookings (office_id, conversation_id, listing_id, marketer_id, mode, starts_at, ends_at, status, customer_name)
                        select ?, c.id, ?, ?, 'WITH_MARKETER', now() + interval '26 hours', now() + interval '27 hours', 'CONFIRMED', ? from conversations c""")
                        .params(office, v[0], v[1], v[2]).update();
            }
        });
        ((ScriptedLlmClient) llm).reset();
        ((ScriptedLlmClient) llm).thenCall("my_viewings", "{\"when\":\"WEEK\"}").thenText("عندك موعد واحد");
        says("وش مواعيدي هالأسبوع");
        assertThat(told()).contains("عميل خالد").contains("0550000751").doesNotContain("عميل سارة");
        assertThat(TenantContext.marketer()).isEmpty();
    }

    @Test
    void aMarketerWithoutItIsAnsweredLikeAnyone() throws Exception {
        TenantContext.run(office, () -> jdbc.sql("update marketers set assistant = false").update());
        ((ScriptedLlmClient) llm).thenText("هلا بك");
        assertThat(says("السلام عليكم")).contains("المساعد الآلي");
        assertThat(one("select origin from conversations", String.class)).isEqualTo("CHAT");
    }

    @Test
    void sayingItIsDoneNeedsItDone() {
        AgentBrain.ToolCallLog ok = new AgentBrain.ToolCallLog("set_price", null, AgentTool.result().put("saved", true)),
                refused = new AgentBrain.ToolCallLog("set_price", null, AgentTool.error("لا")), looked = new AgentBrain.ToolCallLog("find_listings", null, AgentTool.result());
        assertThat(AssistantBrain.saysDoneWithout("تم، غيرت السعر", List.of(looked))).isTrue();
        assertThat(AssistantBrain.saysDoneWithout("تم، غيرت السعر", List.of(refused))).isTrue();
        assertThat(AssistantBrain.saysDoneWithout("تم، غيرت السعر", List.of(looked, ok))).isFalse();
        assertThat(AssistantBrain.saysDoneWithout("عندك موعد الساعة 5", List.of())).isFalse();
    }
}
