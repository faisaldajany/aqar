package sa.waslah.agent.partners;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.admin.OfficeDeletion;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.tenant.TenantContext;

/** Two offices, one property, one customer: what each sees of the other, and what neither does. */
class PartnersTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired Partners partners;
    @Autowired OfficeDeletion deletion;
    @Autowired JdbcClient jdbc;

    UUID owner, asker, villa;
    String tag;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        owner = auth.signup(new AuthService.Signup("مكتب العقار " + tag, "11111111", "مالك", tag + "@own.sa", "password123")).officeId();
        asker = auth.signup(new AuthService.Signup("مكتب العميل " + tag, "22222222", "مالك", tag + "@ask.sa", "password123")).officeId();
        villa = as(owner, () -> jdbc.sql("""
                insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry, owner_name, owner_phone)
                values (?, ?, 'الملقا', 'فيلا', 'SALE', 1900000, '7100000001', current_date + 90, 'أبو سعد', '966551112233') returning id""")
                .params(owner, "فيلا " + tag).query(UUID.class).single());
        as(asker, () -> {
            UUID k = jdbc.sql("insert into contacts (office_id, wa_id, profile_name) values (?, '966550000951', 'عميل سري') returning id").param(asker).query(UUID.class).single();
            UUID c = jdbc.sql("insert into conversations (id, office_id, contact_id, last_message_at, last_inbound_at) values (gen_random_uuid(), ?, ?, now(), now()) returning id")
                    .params(asker, k).query(UUID.class).single();
            return jdbc.sql("insert into leads (conversation_id, office_id, purpose, property_type, districts, budget_max) values (?, ?, 'SALE', 'فيلا', 'الملقا', 2000000)")
                    .params(c, asker).update();
        });
    }

    <T> T as(UUID office, Supplier<T> block) {
        return TenantContext.call(office, block);
    }

    SharedListings.Offered offer(UUID to) {
        return as(to, () -> partners.page()).offered().stream().filter(o -> o.listing().listingId().equals(villa)).findFirst().orElse(null);
    }

    Partners.Seen request(UUID office) {
        return as(office, () -> partners.page()).requests().get(0);
    }

    @Test
    void fromSharingToAnIntroduction() {
        assertThatThrownBy(() -> as(owner, () -> partners.share(villa, new Partners.Share(50, false)))).isInstanceOf(ApiException.class).hasMessageContaining("المالك");
        as(owner, () -> partners.share(villa, new Partners.Share(50, true)));
        SharedListings.Offered seen = offer(asker);
        assertThat(seen.customers()).as("the asker's own customer it suits").isEqualTo(1);
        assertThat(seen.toString()).doesNotContain("أبو سعد").doesNotContain("966551112233");
        assertThat(offer(owner)).as("not one's own").isNull();

        as(asker, () -> partners.ask(new Partners.Ask(villa, "عميل كاش")));
        assertThatThrownBy(() -> as(asker, () -> partners.ask(new Partners.Ask(villa, null)))).as("twice").isInstanceOf(ApiException.class);
        Partners.Seen in = request(owner);
        assertThat(in).returns(true, Partners.Seen::incoming).returns(1, Partners.Seen::customers).returns(50, Partners.Seen::sharePercent).returns(null, Partners.Seen::whatsapp);
        assertThat(in.office()).contains("مكتب العميل");
        assertThat(in.toString()).as("no customer crosses over").doesNotContain("عميل سري").doesNotContain("966550000951");
        assertThat(as(owner, () -> jdbc.sql("select count(*) from office_alerts where kind = 'PARTNER'").query(Integer.class).single())).isEqualTo(1);

        assertThatThrownBy(() -> as(asker, () -> partners.answer(in.id(), true))).as("only the owner answers").isInstanceOf(ApiException.class);
        as(owner, () -> partners.answer(in.id(), true));
        assertThat(request(asker)).returns(RequestStatus.ACCEPTED, Partners.Seen::status).satisfies(r -> assertThat(r.url()).contains("/p/"));
        as(asker, () -> partners.close(in.id()));
        assertThat(request(owner).status()).isEqualTo(RequestStatus.CLOSED);
    }

    @Test
    void aThirdOfficeSeesNoRequest() {
        as(owner, () -> partners.share(villa, new Partners.Share(40, true)));
        as(asker, () -> partners.ask(new Partners.Ask(villa, null)));
        UUID third = auth.signup(new AuthService.Signup("ثالث", "33333333", "مالك", tag + "@third.sa", "password123")).officeId();
        assertThat(as(third, () -> partners.page()).requests()).isEmpty();
        UUID id = request(owner).id();
        assertThatThrownBy(() -> as(third, () -> partners.answer(id, true))).isInstanceOf(ApiException.class);
    }

    @Test
    void whatIsSharedFollowsTheListingAndThePlan() {
        as(owner, () -> partners.share(villa, new Partners.Share(50, true)));
        as(owner, () -> jdbc.sql("update listings set price = 5000000").update());
        assertThat(offer(asker)).satisfies(o -> {
            assertThat(o.listing().price()).isEqualByComparingTo(new BigDecimal("5000000"));
            assertThat(o.customers()).as("over the customer's budget now").isZero();
        });
        as(owner, () -> jdbc.sql("update listings set status = 'SOLD'").update());
        assertThat(offer(asker)).isNull();
        as(owner, () -> jdbc.sql("update listings set status = 'ACTIVE'").update());
        assertThat(offer(asker)).isNotNull();
        as(owner, () -> jdbc.sql("update offices set plan = 'BASIC', subscription_status = 'ACTIVE'").update());
        assertThat(offer(asker)).as("its plan no longer has it").isNull();
    }

    @Test
    void eitherOfficeCanBeDeleted() {
        as(owner, () -> partners.share(villa, new Partners.Share(50, true)));
        as(asker, () -> partners.ask(new Partners.Ask(villa, null)));
        deletion.delete(asker);
        assertThat(as(owner, () -> partners.page()).requests()).isEmpty();
        deletion.delete(owner);
    }
}
