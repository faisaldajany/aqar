package sa.waslah.agent.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.llm.Llm;
import sa.waslah.agent.llm.ScriptedLlmClient;
import sa.waslah.agent.tenant.TenantContext;

/** Property names in other languages: what is translated, what is refused, and whose words win. */
class NamesTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired JdbcClient jdbc;
    @Autowired Names names;
    @Autowired ListingLinks links;
    @Autowired Llm.Client llm;

    UUID office, villa;

    @BeforeEach
    void setUp() {
        ((ScriptedLlmClient) llm).reset();
        office = office();
        as(() -> jdbc.sql("insert into wa_accounts (office_id, waba_id, phone_number_id, access_token_enc, display_phone, is_main) values (?, 'W40', ?, 'x', '+966 50 000 0840', true)").params(office, "PN-40-" + office).update());
        villa = as(() -> jdbc.sql("""
                insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                values (?, 'فيلا 5 غرف بمسبح', 'الملقا', 'فيلا', 'SALE', 1900000, '7100000840', current_date + 90) returning id""").param(office).query(UUID.class).single());
    }

    UUID office() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        return auth.signup(new AuthService.Signup("مكتب الاختبار", "12345678", "مالك", tag + "@t40.sa", "password123")).officeId();
    }

    <T> T as(Supplier<T> block) {
        return TenantContext.call(office, block);
    }

    /** They come in order: «الملقا», then «فيلا 5 غرف بمسبح». The office's name is after them. */
    void answers(String district, String title) {
        ((ScriptedLlmClient) llm).thenExtract("{\"items\":[{\"id\":0,\"text\":\"" + district + "\"},{\"id\":1,\"text\":\"" + title + "\"},{\"id\":2,\"text\":\"Test Office\"}]}");
    }

    @Test
    void namesAreTranslatedOnceAndShownOnThePropertysPage() {
        assertThat(as(() -> names.known("en")).missing()).isEqualTo(3);
        answers("Al Malqa", "5-room villa with a pool");
        Names.Known k = as(() -> names.more("en"));
        assertThat(k.missing()).isZero();
        assertThat(k.words()).containsEntry("الملقا", "Al Malqa").containsEntry("فيلا 5 غرف بمسبح", "5-room villa with a pool");

        String url = (String) as(() -> links.link(villa)).get("url"), code = url.substring(url.lastIndexOf('/') + 1);
        assertThat(links.page(code, "en")).containsEntry("title", "5-room villa with a pool").containsEntry("district", "Al Malqa").containsEntry("office", "Test Office").containsEntry("languages", java.util.List.of("en"));
        assertThat(links.page(code, null)).containsEntry("title", "فيلا 5 غرف بمسبح");
        assertThat(java.net.URLDecoder.decode(links.whatsapp(code, null, "v", "en").toString(), java.nio.charset.StandardCharsets.UTF_8)).contains("5-room villa with a pool in Al Malqa").contains("7100000840");
        assertThat(links.page(code, "fr")).containsEntry("title", "فيلا 5 غرف بمسبح");
    }

    @Test
    void aNumberThatChangedIsNotShown() {
        answers("Al Malqa", "6-room villa with a pool");
        assertThat(as(() -> names.more("en")).words()).containsOnlyKeys("الملقا", "مكتب الاختبار");
        assertThat(Names.faithful("أرض ٤٠٠ م²", "400 m² land")).isTrue();
        assertThat(Names.faithful("شقة غرفتين", "2-room flat")).isTrue();
        assertThat(Names.faithful("شقة", "Flat, call 0500000000")).isFalse();
    }

    @Test
    void theOfficesOwnWordsWinAndAChangedNameIsNewAgain() {
        as(() -> names.set("en", "فيلا 5 غرف بمسبح", "Pool villa, 5 rooms"));
        ((ScriptedLlmClient) llm).thenExtract("{\"items\":[{\"id\":0,\"text\":\"Al Malqa\"},{\"id\":1,\"text\":\"Test Office\"}]}");
        assertThat(as(() -> names.more("en")).words()).containsEntry("فيلا 5 غرف بمسبح", "Pool villa, 5 rooms");
        as(() -> jdbc.sql("update listings set title = 'فيلا بمصعد' where id = ?").param(villa).update());
        assertThat(as(() -> names.known("en")).missing()).isEqualTo(1);
        assertThatThrownBy(() -> as(() -> names.set("en", "نص غريب", "Something"))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> as(() -> names.known("xx"))).isInstanceOf(ApiException.class);
    }

    @Test
    void anotherOfficeSeesNoneOfThem() {
        answers("Al Malqa", "5-room villa with a pool");
        as(() -> names.more("en"));
        assertThat(TenantContext.call(office(), () -> names.known("en")).words()).isEmpty();
    }

    @Test
    void theModelFailingLeavesThemInArabic() {
        assertThat(as(() -> names.more("en")).missing()).isEqualTo(3);
    }
}
