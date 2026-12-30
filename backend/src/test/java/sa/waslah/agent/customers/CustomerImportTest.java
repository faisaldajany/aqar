package sa.waslah.agent.customers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.conversation.ConversationStore;
import sa.waslah.agent.listing.Purpose;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.EmbeddedSignupService;
import sa.waslah.agent.whatsapp.WebhookProcessor;

/** The office's old list: read, matched, and nobody messaged who has not agreed. */
class CustomerImportTest extends IntegrationTest {

    static final String SHEET = """
            الاسم,رقم الجوال,الطلب,الميزانية,موافق
            أبو فهد,0550000801,يبي فيلا شراء بالملقا,2000000,نعم
            سارة,550000802,شراء فيلا بالملقا أو النرجس بحدود مليونين,,
            نورة,٠٥٥٠٠٠٠٨٠٣,عميلة قديمة,,
            خطأ,12345,فيلا,,
            خالد المسوق,0551840061,,,
            """;

    @Autowired AuthService auth;
    @Autowired EmbeddedSignupService signup;
    @Autowired WebhookProcessor processor;
    @Autowired CustomerImport imports;
    @Autowired NewListings newListings;
    @Autowired Customers customers;
    @Autowired Workspace workspace;
    @Autowired ConversationStore conversations;
    @Autowired JdbcClient jdbc;

    UUID office, villa;
    String pn;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@old.sa", "password123")).officeId();
        pn = "PN-I-" + tag;
        as(() -> signup.complete(new EmbeddedSignupService.Request(null, null, pn, true)));
        villa = as(() -> jdbc.sql("""
                insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                values (?, 'فيلا', 'الملقا', 'فيلا', 'SALE', 1900000, '7100000001', current_date + 90) returning id""").param(office).query(UUID.class).single());
        as(() -> jdbc.sql("insert into marketers (office_id, name, wa_phone) values (?, 'خالد', '966551840061')").param(office).update());
        as(() -> jdbc.sql("update wa_templates set status = 'APPROVED' where kind = 'NEW_LISTING'").update());
    }

    <T> T as(Supplier<T> block) {
        return TenantContext.call(office, block);
    }

    CustomerImport.Done add(boolean allAgreed) {
        return as(() -> imports.add("old.csv", SHEET.getBytes(StandardCharsets.UTF_8), null, allAgreed));
    }

    @Test
    void theFileIsReadAsPeopleWriteIt() {
        CustomerImport.Preview p = as(() -> imports.preview("old.csv", SHEET.getBytes(StandardCharsets.UTF_8), null));
        assertThat(p.total()).isEqualTo(5);
        assertThat(p.ready()).isEqualTo(4);
        assertThat(p.matchable()).isEqualTo(2);
        assertThat(p.rows().get(1).phone()).isEqualTo("0550000802");
        assertThat(p.rows().get(1).need()).contains("فيلا").contains("الملقا").contains("النرجس").contains("2,000,000");
        assertThat(p.rows().get(3).problem()).contains("الجوال");
        assertThat(as(() -> jdbc.sql("select count(*) from contacts").query(Integer.class).single())).as("a preview keeps nothing").isZero();
    }

    @Test
    void matchedAtOnceButOnlyWhoAgreedIsWrittenTo() {
        CustomerImport.Done done = add(false);
        assertThat(done).isEqualTo(new CustomerImport.Done(3, 0, 2, 1));
        List<ListingMatches.Match> m = as(() -> newListings.matches(villa));
        assertThat(m).extracting(ListingMatches.Match::name).containsExactly("أبو فهد", "سارة");
        assertThat(m).extracting(ListingMatches.Match::mayWrite).containsExactly(true, false);

        List<ListingAlerts.Result> r = as(() -> newListings.send(villa, m.stream().map(ListingMatches.Match::conversationId).toList()));
        assertThat(r).extracting(ListingAlerts.Result::sent).containsExactly(true, false);
        assertThat(r.get(1).error()).contains("موافقته");

        as(() -> {
            imports.agreed(m.get(1).conversationId());
            return null;
        });
        assertThat(as(() -> newListings.send(villa, List.of(m.get(1).conversationId()))).get(0).sent()).isTrue();
        assertThat(add(true)).as("again: nobody twice").returns(0, CustomerImport.Done::added).returns(3, CustomerImport.Done::known);
    }

    @Test
    void theOldListIsNotTodaysWorkUntilOneWrites() throws Exception {
        add(true);
        assertThat(as(() -> conversations.list(50))).as("nothing said yet, so not in the inbox").isEmpty();
        UUID quiet = as(() -> jdbc.sql("select id from conversations where origin = 'IMPORT' limit 1").query(UUID.class).single());
        assertThat(as(() -> conversations.one(quiet))).as("but a link from their name opens it").isPresent();
        assertThat(as(() -> conversations.one(UUID.randomUUID()))).isEmpty();
        assertThat(as(() -> workspace.stats()).get("inquiriesToday")).isEqualTo(0);
        assertThat(as(() -> customers.list(null, null, null, null, null, null, null, null, null)).get("total")).isEqualTo(3);

        processor.process("""
                {"object":"whatsapp_business_account","entry":[{"id":"W","changes":[{"field":"messages","value":{
                "messaging_product":"whatsapp","metadata":{"phone_number_id":"%s"},
                "messages":[{"from":"966550000803","id":"wamid.%s","timestamp":"%d","type":"text","text":{"body":"السلام عليكم"}}]}}]}]}"""
                .formatted(pn, UUID.randomUUID(), Instant.now().getEpochSecond()).getBytes(StandardCharsets.UTF_8));
        assertThat(as(() -> conversations.list(50))).hasSize(1);
        assertThat(as(() -> workspace.stats()).get("inquiriesToday")).isEqualTo(1);
    }

    @Test
    void thePlanDecides() {
        as(() -> jdbc.sql("update offices set plan = 'STARTER', subscription_status = 'ACTIVE'").update());
        assertThatThrownBy(() -> add(true)).isInstanceOf(ApiException.class).hasMessageContaining("الأساسي");
    }

    @Test
    void readsANoteAndNothingThatIsNotThere() {
        WantedWords w = WantedWords.in("يبي يستأجر شقة 3 غرف بحي بدر بـ 45 ألف");
        assertThat(w).returns(Purpose.RENT, WantedWords::purpose).returns("شقة", WantedWords::type).returns(List.of("بدر"), WantedWords::districts);
        assertThat(w.budget()).isEqualByComparingTo("45000");
        assertThat(WantedWords.in("شراء دور بالنسيم الشرقي 2 مليون ونص")).satisfies(x -> {
            assertThat(x.districts()).containsExactly("النسيم الشرقي");
            assertThat(x.budget()).isEqualByComparingTo("2500000");
        });
        assertThat(WantedWords.in("فلة للشراء للملقا 1,850,000").budget()).isEqualByComparingTo("1850000");
        WantedWords none = WantedWords.in("صباح الخير، بدور لي أحد يساعدني، جوالي 0551234567");
        assertThat(none).isEqualTo(new WantedWords(null, null, List.of(), null));
    }
}
