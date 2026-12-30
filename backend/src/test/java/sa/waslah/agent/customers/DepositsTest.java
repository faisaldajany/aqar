package sa.waslah.agent.customers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.auth.AuthService;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.tenant.TenantContext;

/** العربون: within the law's limit, one on a property, and the property off the market only while it is paid. */
class DepositsTest extends IntegrationTest {

    @Autowired AuthService auth;
    @Autowired Deposits deposits;
    @Autowired JdbcClient jdbc;

    UUID office, villa, customer;

    @BeforeEach
    void setUp() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        office = auth.signup(new AuthService.Signup("مكتب " + tag, "12345678", "مالك", tag + "@dep.sa", "password123")).officeId();
        TenantContext.run(office, () -> {
            villa = jdbc.sql("""
                    insert into listings (office_id, title, district, property_type, purpose, price, ad_license, license_expiry)
                    values (?, 'فيلا', 'الملقا', 'فيلا', 'SALE', 2000000, '7100000111', current_date + 90) returning id""").param(office).query(UUID.class).single();
            UUID k = jdbc.sql("insert into contacts (office_id, wa_id, profile_name) values (?, '966551990001', 'سعد') returning id").param(office).query(UUID.class).single();
            customer = jdbc.sql("insert into conversations (id, office_id, contact_id) values (gen_random_uuid(), ?, ?) returning id").params(office, k).query(UUID.class).single();
        });
    }

    <T> T as(Supplier<T> block) {
        return TenantContext.call(office, block);
    }

    boolean ask(long amount, LocalDate due) {
        return as(() -> deposits.ask(new Deposits.Ask(customer, villa, BigDecimal.valueOf(amount), Deposits.Holder.OWNER, due)));
    }

    UUID live() {
        return (UUID) as(() -> deposits.list()).get(0).get("id");
    }

    String listing() {
        return as(() -> jdbc.sql("select status from listings where id = ?").param(villa).query(String.class).single());
    }

    void close(Deposits.End end) {
        UUID id = live();
        TenantContext.run(office, () -> deposits.close(id, end));
    }

    @Test
    void atMostFivePercentAndOneAtATime() {
        LocalDate week = Riyadh.today().plusDays(7);
        assertThatThrownBy(() -> ask(100_001, week)).isInstanceOf(ApiException.class).hasMessageContaining("100,000");
        assertThatThrownBy(() -> ask(50_000, Riyadh.today().minusDays(1))).isInstanceOf(ApiException.class);
        assertThat(ask(100_000, week)).as("no number is linked, so the office is told it did not arrive").isFalse();
        assertThatThrownBy(() -> ask(50_000, week)).isInstanceOf(ApiException.class);
        assertThat(listing()).as("asked is not paid").isEqualTo("ACTIVE");
    }

    @Test
    void paidHidesItAndReturnedBringsItBack() {
        ask(50_000, Riyadh.today().plusDays(7));
        assertThatThrownBy(() -> close(Deposits.End.RETURNED)).as("nothing arrived to return").isInstanceOf(ApiException.class);
        UUID id = live();
        as(() -> deposits.paid(id));
        assertThat(listing()).isEqualTo("HIDDEN");
        assertThatThrownBy(() -> as(() -> deposits.paid(id))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> close(Deposits.End.CANCELLED)).as("money that arrived is returned, not called off").isInstanceOf(ApiException.class);
        close(Deposits.End.RETURNED);
        assertThat(listing()).isEqualTo("ACTIVE");

        ask(50_000, Riyadh.today().plusDays(7));
        UUID second = live();
        as(() -> deposits.paid(second));
        close(Deposits.End.DONE);
        assertThat(listing()).isEqualTo("SOLD");
    }

    @Test
    void theOfficeIsToldOnceWhenItsDayPasses() {
        LocalDate today = Riyadh.today();
        ask(50_000, today);
        assertThat(as(() -> deposits.warn(today))).isZero();
        assertThat(as(() -> deposits.warn(today.plusDays(1)))).isEqualTo(1);
        assertThat(as(() -> deposits.warn(today.plusDays(2)))).isZero();
    }
}
