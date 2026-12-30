package sa.waslah.agent.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.customers.Sandbox;
import sa.waslah.agent.listing.ListingInput;
import sa.waslah.agent.listing.ListingStore;
import sa.waslah.agent.listing.MarketerStore;
import sa.waslah.agent.listing.PropertyOffers;
import sa.waslah.agent.llm.Llm;
import sa.waslah.agent.llm.ScriptedLlmClient;
import sa.waslah.agent.report.DailyReport;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.MockWhatsAppClient;
import sa.waslah.agent.whatsapp.WebhookProcessor;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** End to end: webhook → agent (scripted model) → tools on the real DB → reply through WhatsApp mock. */
@TestPropertySource(properties = "waslah.agent.enabled=true")
class AgentFlowTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired ListingStore listings;
    @Autowired MarketerStore marketers;
    @Autowired Llm.Client llm;
    @Autowired WhatsAppClient whatsapp;
    @Autowired JdbcClient jdbc;
    @Autowired Sandbox sandbox;

    UUID office;
    String phoneNumberId;
    String customer;
    String license = "7200418836";

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب الأفق " + tag, "12345678", "مالك", tag + "@agent.sa", "password123")).officeId();
        phoneNumberId = "PN-" + tag;
        customer = "9665" + String.valueOf(Math.abs(tag.hashCode()) % 100000000 + 100000000).substring(1);
        TenantContext.run(office, () -> {
            signup.complete(new EmbeddedSignupService.Request(null, null, phoneNumberId, true));
            marketers.insert(office, "خالد العتيبي", "966551840022", List.of("النرجس"));
            listings.insert(office, Map.of(
                    "title", "فيلا درج داخلي", "district", "النرجس", "propertyType", "فلة", "purpose", "SALE",
                    "price", new BigDecimal("1950000"), "areaSqm", new BigDecimal("375"), "rooms", 5,
                    "adLicense", license, "licenseExpiry", LocalDate.now().plusMonths(4)));
        });
        ((ScriptedLlmClient) llm).reset();
        ((MockWhatsAppClient) whatsapp).reset();
    }

    @Test
    void answersWithToolResultsAndLogsTheRun() throws Exception {
        ((ScriptedLlmClient) llm)
                .thenCall("save_lead", "{\"purpose\":\"SALE\",\"property_type\":\"فيلا\",\"districts\":\"النرجس\",\"budget_max\":2000000,\"payment\":\"CASH\"}")
                .thenCall("search_listings", "{\"purpose\":\"SALE\",\"property_type\":\"فيلا\",\"district\":\"حي النرجس\",\"max_price\":2000000}")
                .thenText("هلا، معك المساعد الآلي لمكتب الأفق. عندنا فيلا درج داخلي في النرجس 375 م² بـ1,950,000 ريال، ترخيص " + license + ". تبي معاينة؟");

        inbound("wamid.a1", "ابغى فيلا في النرجس بحدود مليونين كاش");

        String sent = await(() -> lastSentText());
        assertThat(sent).as(() -> "agent run: " + TenantContext.call(office, () -> jdbc.sql(
                "select outcome || ' | ' || coalesce(error, '') || ' | ' || tool_calls::text from agent_runs")
                .query(String.class).list())).contains(license);
        // The model's second call saw the listing returned by the real search.
        Llm.Request third = ((ScriptedLlmClient) llm).requests().get(2);
        assertThat(third.turns().toString()).contains(license);
        assertThat(TenantContext.call(office, () -> jdbc.sql("select payment from leads").query(String.class).single()))
                .isEqualTo("CASH");
        assertThat(TenantContext.call(office, () -> jdbc.sql("select outcome from agent_runs").query(String.class).single()))
                .isEqualTo("replied");
    }

    @Test
    void aMessageSentWhileTheAgentIsWritingIsAnsweredNext() throws Exception {
        ((ScriptedLlmClient) llm).thenText("كم ميزانيتك؟").thenText("وكم غرفة تبي؟").whileWriting(() -> {
            // WhatsApp's request comes on its own thread
            Thread t = new Thread(() -> {
                try {
                    inbound("wamid.mid2", "وبحدود مليونين");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            t.start();
            try {
                t.join();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        inbound("wamid.mid1", "ابغى فيلا في النرجس");

        await(() -> "وكم غرفة تبي؟".equals(lastSentText()) ? "yes" : null);
        List<Llm.Turn> seen = ((ScriptedLlmClient) llm).requests().get(1).turns();
        assertThat(seen).hasSize(3);
        assertThat(seen.get(1).toString()).contains("كم ميزانيتك؟");
        assertThat(seen.get(2)).isEqualTo(new Llm.UserText("وبحدود مليونين"));
    }

    @Autowired MissedMessages missed;
    @Autowired ConversationStore chats;

    @Test
    void aMessageLeftByARestartIsAnsweredOnce() throws Exception {
        ((ScriptedLlmClient) llm).thenText("هلا بك").thenText("وصلتني رسالتك، كم ميزانيتك؟");
        inbound("wamid.miss1", "السلام عليكم");
        await(() -> lastSentText());
        assertThat(TenantContext.call(office, () -> missed.pickUp(office))).as("answered already").isZero();
        // Stored, and then the server stopped.
        UUID chat = TenantContext.call(office, () -> jdbc.sql("select id from conversations").query(UUID.class).single());
        TenantContext.run(office, () -> {
            jdbc.sql("update messages set created_at = created_at - interval '20 minutes'").update();
            jdbc.sql("update agent_runs set created_at = created_at - interval '20 minutes'").update();
            chats.insertMessage(office, chat, "wamid.miss2", ConversationStore.Sender.CUSTOMER, "text", "أبي فيلا", null, "received", Instant.now().minusSeconds(300));
        });
        assertThat(TenantContext.call(office, () -> missed.pickUp(office))).isEqualTo(1);
        await(() -> "وصلتني رسالتك، كم ميزانيتك؟".equals(lastSentText()) ? "yes" : null);
        await(() -> TenantContext.call(office, () -> jdbc.sql("select count(*) from agent_runs").query(Integer.class).single()).equals(2) ? "yes" : null);
        assertThat(TenantContext.call(office, () -> missed.pickUp(office))).isZero();
    }

    @Test
    void aReplyThatCouldNotBeSentReachesTheOffice() throws Exception {
        ((ScriptedLlmClient) llm).thenText("هلا بك");
        ((MockWhatsAppClient) whatsapp).refuse(customer);
        inbound("wamid.ref1", "السلام عليكم");
        assertThat(await(() -> TenantContext.call(office, () -> jdbc.sql("select message from office_alerts where kind = 'REPLY_FAILED'").query(String.class).optional().orElse(null))))
                .contains("رد عليه");
        assertThat(await(() -> TenantContext.call(office, () -> jdbc.sql("select outcome from agent_runs").query(String.class).optional().orElse(null)))).isEqualTo("error");
        assertThat(TenantContext.call(office, () -> jdbc.sql("select count(*) from agent_sessions").query(Integer.class).single())).as("nothing arrived, nothing is counted").isZero();
    }

    @Test
    void aBidInTheChatWaitsForTheOffice() throws Exception {
        String id = TenantContext.call(office, () -> {
            jdbc.sql("update listings set price_type = 'BID', limit_price = 2222222").update();
            return jdbc.sql("select id::text from listings").query(String.class).single();
        });
        ((ScriptedLlmClient) llm)
                .thenCall("search_listings", "{\"purpose\":\"SALE\",\"district\":\"النرجس\"}")
                .thenCall("place_bid", "{\"listing_id\":\"" + id + "\",\"amount\":2000000}")
                .thenText("سجلت سومتك 2,000,000 ريال على الفيلا، ترخيص " + license + "، والمكتب بيتواصل معك");
        inbound("wamid.bid1", "أسوم فيلا النرجس بمليونين");

        assertThat(await(() -> lastSentText())).contains("سجلت سومتك");
        assertThat(TenantContext.call(office, () -> jdbc.sql("select amount::bigint || status from listing_bids").query(String.class).single())).isEqualTo("2000000PENDING");
        assertThat(TenantContext.call(office, () -> jdbc.sql("select price::bigint from listings").query(Long.class).single())).as("until the office accepts").isEqualTo(1_950_000L);
        assertThat(TenantContext.call(office, () -> jdbc.sql("select count(*) from handoffs").query(Integer.class).single())).as("a bid is not a handoff").isZero();
        assertThat(((ScriptedLlmClient) llm).requests().toString()).as("the owner's limit is never shown to the model").contains("BID").doesNotContain("2222222");
        assertThat(TenantContext.call(office, () -> jdbc.sql("select count(*) from listing_views where first_shown_at is not null").query(Integer.class).single())).isEqualTo(1);
    }

    @Test
    void aBidIsNotClaimedWithoutBeingRecorded() {
        assertThat(ReplyGuard.correction("سجّلت سومتك مليونين", Set.of("search_listings"), false)).isEqualTo(ReplyGuard.MUST_BID);
        assertThat(ReplyGuard.correction("سجلت سومتك مليونين", Set.of("place_bid"), false)).isNull();
        assertThat(ReplyGuard.correction("واصل السوم مليون وثمانمية، بكم تسومها؟", Set.of("search_listings"), false)).isNull();
    }

    @Test
    void askingForTheLastPriceIsNeverJustAnsweredWithTheAsk() {
        assertThat(ReplyGuard.haggling("كم آخر سعر للدوبلكس؟", "الدوبلكس بسعر 1,780,000 ريال")).isEqualTo(ReplyGuard.MUST_NEGOTIATE);
        assertThat(ReplyGuard.haggling("كم آخر سعر؟", "وش الدوبلكس اللي تقصده بحدود ميزانيتك؟")).isEqualTo(ReplyGuard.MUST_NEGOTIATE);
        assertThat(ReplyGuard.haggling("تنزلون السعر؟", "السعر ثابت")).isEqualTo(ReplyGuard.MUST_NEGOTIATE);
        assertThat(ReplyGuard.haggling("كم آخر سعر؟", "الحد 6,500,000 ريال")).isNull();
        assertThat(ReplyGuard.haggling("كم آخر سعر؟", "المالك ما أعلن حداً، والسوم واصل 3,000,000")).isNull();
        assertThat(ReplyGuard.haggling("وش أرخص شي عندكم؟", "عندنا شقة بـ42,000 ريال")).isNull();
    }

    @Test
    void replyWithAnUnknownLicenseIsBlockedAndHandedOff() throws Exception {
        for (int i = 0; i <= AgentBrain.MAX_REPAIRS; i++) ((ScriptedLlmClient) llm).thenText("فيلا ممتازة ترخيصها 7299999999");
        inbound("wamid.b1", "عندكم فلل؟");

        // The first reply of a conversation carries the introduction in front of the fallback.
        assertThat(await(() -> lastSentText())).contains("المساعد الآلي").endsWith(AgentPrompt.FALLBACK_REPLY);
        assertThat(TenantContext.call(office, () -> jdbc.sql("select count(*) from handoffs").query(Integer.class).single()))
                .isEqualTo(1);
        Boolean paused = TenantContext.call(office, () -> jdbc.sql(
                "select agent_paused_until > now() from conversations").query(Boolean.class).single());
        assertThat(paused).isTrue();
    }

    @Test
    void voiceNotesAreWrittenOutAndAnswered() throws Exception {
        ((ScriptedLlmClient) llm).thenHear("أبي فيلا بالنرجس").thenText("هلا بك، معك المساعد الآلي لمكتب الأفق. كم ميزانيتك؟");
        String body = envelope("""
                "messages":[{"from":"%s","id":"wamid.v2","timestamp":"%d","type":"audio","audio":{"id":"MEDIA2","mime_type":"audio/ogg; codecs=opus"}}]"""
                .formatted(customer, Instant.now().getEpochSecond()));
        processor.process(body.getBytes(StandardCharsets.UTF_8));

        assertThat(await(() -> lastSentText())).contains("كم ميزانيتك");
        assertThat(((ScriptedLlmClient) llm).requests().get(0).turns().toString()).contains("[رسالة صوتية] أبي فيلا بالنرجس");
        // The inbox shows what was said.
        assertThat(TenantContext.call(office, () -> jdbc.sql("select body from messages where type = 'audio'").query(String.class).single()))
                .isEqualTo("أبي فيلا بالنرجس");
    }

    @Test
    void aPhotoOfAnAdIsReadAndAnswered() throws Exception {
        ((MockWhatsAppClient) whatsapp).mediaType("image/jpeg");
        ((ScriptedLlmClient) llm).thenSee("{\"is_ad\":true,\"property_type\":\"فيلا\",\"district\":\"النرجس\",\"purpose\":\"SALE\",\"ad_license\":\"" + license + "\"}")
                .thenText("هلا بك، معك المساعد الآلي لمكتب الأفق. كم ميزانيتك؟");
        processor.process(envelope("""
                "messages":[{"from":"%s","id":"wamid.p1","timestamp":"%d","type":"image","image":{"id":"MEDIA3","mime_type":"image/jpeg","caption":"موجودة؟"}}]"""
                .formatted(customer, Instant.now().getEpochSecond())).getBytes(StandardCharsets.UTF_8));

        assertThat(await(() -> lastSentText())).contains("كم ميزانيتك");
        assertThat(((ScriptedLlmClient) llm).requests().get(0).turns().toString()).contains("موجودة؟").contains("إعلان: فيلا للبيع في النرجس، ترخيص " + license);
    }

    @Test
    void aPropertyOwnerAnsweringTheirReportGoesToTheOffice() throws Exception {
        TenantContext.run(office, () -> {
            jdbc.sql("update listings set owner_name = 'أبو سعد', owner_phone = ?, owner_weekly = true").param(customer).update();
            jdbc.sql("insert into owner_reports (office_id, owner_phone, week, status, body) values (?, ?, current_date, 'SENT', 'x')")
                    .params(office, customer).update();
        });
        inbound("wamid.o1", "كم آخر سومة وصلتكم؟");
        String summary = await(() -> TenantContext.call(office, () -> jdbc.sql("select summary from handoffs").query(String.class).optional().orElse(null)));
        assertThat(summary).contains("مالك العقار").contains("كم آخر سومة");
        assertThat(((ScriptedLlmClient) llm).requests()).isEmpty();
        assertThat(lastSentText()).isNull();
    }

    @Test
    void voiceNoteThatIsNotUnderstoodGetsTheTextPrompt() throws Exception {
        String body = envelope("""
                "messages":[{"from":"%s","id":"wamid.v1","timestamp":"%d","type":"audio","audio":{"id":"MEDIA1","mime_type":"audio/ogg"}}]"""
                .formatted(customer, Instant.now().getEpochSecond()));
        processor.process(body.getBytes(StandardCharsets.UTF_8));

        assertThat(await(() -> lastSentText())).isEqualTo(AgentPrompt.VOICE_NOTE_REPLY);
        assertThat(((ScriptedLlmClient) llm).requests()).isEmpty();
    }

    @Test
    void negotiationHandsOffToTheDistrictMarketer() throws Exception {
        ((ScriptedLlmClient) llm)
                .thenCall("save_lead", "{\"districts\":\"النرجس\"}")
                .thenCall("handoff_to_marketer", "{\"reason\":\"NEGOTIATION\",\"summary\":\"يطلب خصم على فيلا النرجس\"}")
                .thenText("السعر يحدده المكتب، بحوّلك للأستاذ خالد ويتواصل معك.");
        inbound("wamid.c1", "كم آخر سعر للفيلا؟ تنزلون؟");

        await(() -> lastSentText());
        String marketer = TenantContext.call(office, () -> jdbc.sql("""
                select m.name from handoffs h join marketers m on m.id = h.marketer_id""").query(String.class).single());
        assertThat(marketer).isEqualTo("خالد العتيبي");
    }

    @Test
    void listingCardSendsPinAndPhotos() throws Exception {
        UUID id = TenantContext.call(office, () -> listings.upsert(office, new ListingInput(
                "فيلا مودرن", "الياسمين", "فيلا", "SALE", new BigDecimal("2350000"), null, 6, "7200433019",
                LocalDate.now().plusMonths(6), true, null, 24.8233, 46.6402, "https://youtu.be/tour", List.of(
                "https://img.example/1.jpg", "https://img.example/2.jpg"), null, "MANUAL", null)).id());
        ((ScriptedLlmClient) llm)
                .thenCall("search_listings", "{\"district\":\"الياسمين\"}")
                .thenCall("send_listing_card", "{\"listing_id\":\"" + id + "\"}")
                .thenText("أرسلت لك الموقع والصور، وهذا رابط الجولة: https://youtu.be/tour");
        inbound("wamid.card1", "ابي أشوف صور فيلا الياسمين وموقعها");

        await(() -> lastSentText());
        List<String> kinds = ((MockWhatsAppClient) whatsapp).sent().stream()
                .filter(s -> s.phoneNumberId().equals(phoneNumberId)).map(MockWhatsAppClient.Sent::kind).toList();
        assertThat(kinds).containsExactly("location", "image", "image", "text");
    }

    @Test
    void dailyCapSilencesTheAgentAndAlertsTheOffice() throws Exception {
        ((ScriptedLlmClient) llm).thenText("هلا بك");
        inbound("wamid.cap1", "السلام عليكم");
        await(() -> lastSentText());
        TenantContext.run(office, () -> {
            UUID conv = jdbc.sql("select id from conversations").query(UUID.class).single();
            for (int i = 0; i < 49; i++) {
                jdbc.sql("insert into agent_runs (office_id, conversation_id, model, outcome) values (?, ?, 'x', 'replied')")
                        .params(office, conv).update();
            }
        });
        ((MockWhatsAppClient) whatsapp).reset();
        inbound("wamid.cap2", "مرحبا مرة ثانية");

        String alert;
        try {
            alert = await(() -> TenantContext.call(office, () -> jdbc.sql(
                    "select kind from office_alerts where kind = 'REPLY_CAP'").query(String.class).optional().orElse(null)));
        } catch (AssertionError err) {
            throw new AssertionError("runs: " + TenantContext.call(office, () -> jdbc.sql(
                    "select outcome || ':' || coalesce(error, '') from agent_runs where outcome <> 'replied' or error is not null")
                    .query(String.class).list()) + " total=" + TenantContext.call(office, () -> jdbc.sql(
                    "select count(*) from agent_runs").query(Integer.class).single()) + " sent=" + lastSentText());
        }
        assertThat(alert).isEqualTo("REPLY_CAP");
        assertThat(lastSentText()).isNull();
    }

    @Test
    void expiredSubscriptionStopsTheAgentAndAlertsTheOffice() throws Exception {
        TenantContext.run(office, () -> jdbc.sql("update offices set subscription_status = 'EXPIRED'").update());
        ((ScriptedLlmClient) llm).thenText("هلا بك");
        inbound("wamid.exp1", "السلام عليكم");
        String alert = await(() -> TenantContext.call(office, () -> jdbc.sql(
                "select kind from office_alerts where kind = 'AGENT_STOPPED'").query(String.class).optional().orElse(null)));
        assertThat(alert).isEqualTo("AGENT_STOPPED");
        assertThat(lastSentText()).isNull();
    }

    @Test
    void conversationsAreCountedOncePer24Hours() throws Exception {
        ((ScriptedLlmClient) llm).thenText("هلا بك").thenText("أبشر");
        inbound("wamid.c1", "السلام عليكم");
        await(() -> lastSentText());
        ((MockWhatsAppClient) whatsapp).reset();
        inbound("wamid.c2", "أبي شقة");
        await(() -> lastSentText());
        assertThat(TenantContext.call(office, () -> jdbc.sql("select count(*) from agent_sessions").query(Integer.class).single())).isEqualTo(1);
    }

    @Test
    void starterPlanHandsNewConversationsToTheOfficeAtItsLimit() throws Exception {
        // 100 conversations already used this month by another customer.
        TenantContext.run(office, () -> {
            jdbc.sql("update offices set plan = 'STARTER', subscription_status = 'ACTIVE'").update();
            UUID contact = jdbc.sql("insert into contacts (office_id, wa_id) values (?, '966500000001') returning id")
                    .param(office).query(UUID.class).single();
            UUID other = jdbc.sql("""
                    insert into conversations (id, office_id, contact_id, last_message_at)
                    values (gen_random_uuid(), ?, ?, now()) returning id""").params(office, contact).query(UUID.class).single();
            jdbc.sql("insert into agent_sessions (office_id, conversation_id) select ?, ? from generate_series(1, 100)")
                    .params(office, other).update();
        });
        ((ScriptedLlmClient) llm).thenText("هلا");
        inbound("wamid.s1", "أبي فيلا");
        String alert = await(() -> TenantContext.call(office, () -> jdbc.sql(
                "select kind from office_alerts where kind = 'PLAN_LIMIT'").query(String.class).optional().orElse(null)));
        assertThat(alert).isEqualTo("PLAN_LIMIT");
        assertThat(lastSentText()).isNull();
    }

    @Test
    void sandboxChatGetsAgentRepliesWithoutWhatsApp() throws Exception {
        ((ScriptedLlmClient) llm).thenText("هلا بك، أنا المساعد الآلي للمكتب. وش تدور؟");
        TenantContext.run(office, () -> sandbox.send(new Sandbox.Send("السلام عليكم")));
        String reply = await(() -> TenantContext.call(office, () -> jdbc.sql("""
                select m.body from messages m join conversations c on c.id = m.conversation_id
                join contacts k on k.id = c.contact_id where k.wa_id = 'sandbox' and m.sender = 'AGENT'""")
                .query(String.class).optional().orElse(null)));
        assertThat(reply).contains("المساعد الآلي");
        assertThat(((MockWhatsAppClient) whatsapp).sent()).as("nothing sent to WhatsApp").isEmpty();
        assertThat(TenantContext.call(office, () -> dailyReport.build(Riyadh.today())).numbers()).as("trying it out is not a customer").containsEntry("inquiries", 0);

        TenantContext.run(office, () -> sandbox.reset());
        assertThat(TenantContext.call(office, () -> jdbc.sql(
                "select count(*) from contacts where wa_id = 'sandbox'").query(Integer.class).single())).isZero();
    }

    @Autowired PropertyOffers offers;
    @Autowired DailyReport dailyReport;

    @Test
    void anOwnerOffersTheirPropertyAndItBecomesAListing() throws Exception {
        ((ScriptedLlmClient) llm)
                .thenCall("save_property_offer", "{\"purpose\":\"SALE\",\"property_type\":\"فيلا\",\"district\":\"العارض\",\"price\":2100000,\"rooms\":0}")
                .thenText("هلا، معك المساعد الآلي. كم مساحتها؟ وأرسل لي صورها");
        inbound("wamid.of1", "عندي فيلا بالعارض أبي أبيعها بمليونين ومية");
        await(() -> lastSentText());
        assertThat(((ScriptedLlmClient) llm).requests().get(1).turns().toString()).contains("area_sqm").contains("photos");
        processor.process(envelope("""
                "messages":[{"from":"%s","id":"wamid.of2","timestamp":"%d","type":"image","image":{"id":"PIC1","mime_type":"image/jpeg"}}]"""
                .formatted(customer, Instant.now().getEpochSecond())).getBytes(StandardCharsets.UTF_8));

        ((MockWhatsAppClient) whatsapp).mediaType("image/jpeg");
        List<Map<String, Object>> list = TenantContext.call(office, () -> {
            jdbc.sql("select id from property_offers").query(UUID.class).list().forEach(offers::collect);
            return offers.list();
        });
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("district")).isEqualTo("العارض");
        assertThat((List<?>) list.get(0).get("photos")).hasSize(1);
        assertThat(TenantContext.call(office, () -> jdbc.sql("select count(*) from office_alerts where kind = 'PROPERTY_OFFER'").query(Integer.class).single())).isEqualTo(1);

        TenantContext.run(office, () -> {
            UUID l = jdbc.sql("select id from listings").query(UUID.class).single();
            assertThat(offers.accept((UUID) list.get(0).get("id"), new PropertyOffers.Accept(l)).get("photos")).isEqualTo(1);
            assertThat(jdbc.sql("select owner_phone from listings").query(String.class).single()).isEqualTo(customer);
            assertThat(offers.list().get(0).get("status")).isEqualTo("ACCEPTED");
        });
    }

    @Test
    void theLicenseFromAPublicPageFindsThatListing() throws Exception {
        ((ScriptedLlmClient) llm).thenCall("search_listings", "{\"ad_license\":\"" + license + "\"}")
                .thenText("هلا، معك المساعد الآلي. الفيلا بـ1,950,000 ريال، ترخيص " + license);
        inbound("wamid.l1", "السلام عليكم، أبي تفاصيل فيلا درج داخلي في النرجس، ترخيص الإعلان " + license);
        assertThat(await(() -> lastSentText())).contains(license);
        assertThat(((ScriptedLlmClient) llm).requests().get(1).turns().toString()).contains("EXACT").contains("فيلا درج داخلي");
    }

    private void inbound(String wamid, String text) throws Exception {
        String body = envelope("""
                "contacts":[{"profile":{"name":"أبو عبدالله"},"wa_id":"%s"}],
                "messages":[{"from":"%s","id":"%s","timestamp":"%d","type":"text","text":{"body":"%s"}}]"""
                .formatted(customer, customer, wamid, Instant.now().getEpochSecond(), text));
        processor.process(body.getBytes(StandardCharsets.UTF_8));
    }

    private String envelope(String inner) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},%s}}]}]}""".formatted(phoneNumberId, inner);
    }

    private String lastSentText() {
        List<MockWhatsAppClient.Sent> sent = ((MockWhatsAppClient) whatsapp).sent().stream()
                .filter(s -> s.phoneNumberId().equals(phoneNumberId) && s.kind().equals("text")).toList();
        return sent.isEmpty() ? null : sent.get(sent.size() - 1).content();
    }

    private static <T> T await(Supplier<T> probe) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        while (Instant.now().isBefore(deadline)) {
            T v = probe.get();
            if (v != null) return v;
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for the agent");
    }
}
