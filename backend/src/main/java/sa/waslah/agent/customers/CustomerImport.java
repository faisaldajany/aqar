package sa.waslah.agent.customers;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Money;
import sa.waslah.agent.common.SaudiNumbers;
import sa.waslah.agent.listing.Purpose;
import sa.waslah.agent.listing.importing.SheetReader;
import sa.waslah.agent.tenant.TenantContext;
import sa.waslah.agent.whatsapp.WaAccounts;

/**
 * The customers an office had before Hidaa, from its spreadsheet. They are matched to its properties at once. WhatsApp
 * allows writing first only to people who agreed, so one who has not is shown and never messaged until the office says
 * they did, or they write themselves. The file is read twice and never kept.
 */
@Service
public class CustomerImport {

    private static final int SHOWN = 50;

    record Column(String field, String label, boolean required, Integer column) {
    }

    record Shown(int row, String name, String phone, String need, String problem) {
    }

    /** @param matchable how many say enough to be held against a property */
    record Preview(List<String> headers, List<Column> fields, int total, int ready, int matchable, int invalid, List<Shown> rows) {
    }

    /** @param known already the office's customers; @param listings how many of its properties now have someone waiting */
    record Done(int added, int known, int skipped, int listings) {
    }

    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final WaAccounts accounts;
    private final PlanLimits plans;
    private final NewListings listings;

    CustomerImport(JdbcClient jdbc, ObjectMapper json, WaAccounts accounts, PlanLimits plans, NewListings listings) {
        this.jdbc = jdbc;
        this.json = json;
        this.accounts = accounts;
        this.plans = plans;
        this.listings = listings;
    }

    /** @param chosen the columns as the office set them; null to guess */
    Preview preview(String fileName, byte[] file, Map<CustomerRow.Field, Integer> chosen) {
        SheetReader.Table t = SheetReader.read(fileName, file);
        Map<CustomerRow.Field, Integer> columns = chosen == null ? CustomerRow.guess(t.headers()) : chosen;
        int ready = 0, matchable = 0;
        List<Shown> shown = new ArrayList<>();
        for (int i = 0; i < t.rows().size(); i++) {
            CustomerRow r = CustomerRow.read(t.rows().get(i), columns);
            if (r.phone() != null) ready++;
            if (r.phone() != null && r.matchable()) matchable++;
            if (shown.size() < SHOWN) {
                shown.add(new Shown(i + 2, r.name(), SaudiNumbers.forReading(r.phone()), need(r),
                        r.phone() == null ? "رقم الجوال غير صحيح" : r.matchable() ? null : "ينقصه " + r.missing()));
            }
        }
        List<Column> fields = Arrays.stream(CustomerRow.Field.values()).map(f -> new Column(f.name(), f.label, f.required, columns.get(f))).toList();
        return new Preview(t.headers(), fields, t.rows().size(), ready, matchable, t.rows().size() - ready, shown);
    }

    /** @param allAgreed the office says everyone in the file agreed to its messages */
    Done add(String fileName, byte[] file, Map<CustomerRow.Field, Integer> chosen, boolean allAgreed) {
        plans.require(PlanLimits.Feature.OLD_CUSTOMERS);
        SheetReader.Table t = SheetReader.read(fileName, file);
        Map<CustomerRow.Field, Integer> columns = chosen == null ? CustomerRow.guess(t.headers()) : chosen;
        if (columns.get(CustomerRow.Field.PHONE) == null) throw ApiException.badRequest("no_phone_column", "حدد عمود الجوال");
        Set<String> team = Set.copyOf(jdbc.sql("select wa_phone from marketers where active").query(String.class).list());
        Map<String, CustomerRow> people = new LinkedHashMap<>(); // the last row for a number wins
        for (List<String> cells : t.rows()) {
            CustomerRow r = CustomerRow.read(cells, columns);
            if (r.phone() != null && !team.contains(r.phone())) people.put(r.phone(), r);
        }
        int added = people.isEmpty() ? 0 : store(people.values().stream().toList(), allAgreed);
        return new Done(added, people.size() - added, t.rows().size() - people.size(), listings.counts().size());
    }

    /** One statement for the whole file. A customer the office already has keeps their chat and what they asked for. */
    private int store(List<CustomerRow> people, boolean allAgreed) {
        UUID number = accounts.main().map(WaAccounts.Account::id).orElse(null);
        return jdbc.sql("""
                        with r as (
                            select * from jsonb_to_recordset(cast(:rows as jsonb))
                                as x(phone text, name text, purpose text, type text, districts text, budget numeric, notes text, agreed boolean)
                        ), k as (
                            insert into contacts (office_id, wa_id, profile_name, may_write)
                            select :office, phone, name, agreed or :all from r
                            on conflict (office_id, wa_id) do update set may_write = contacts.may_write or excluded.may_write,
                                profile_name = coalesce(contacts.profile_name, excluded.profile_name)
                            returning id, wa_id
                        ), c as (
                            insert into conversations (id, office_id, contact_id, wa_account_id, origin)
                            select gen_random_uuid(), :office, k.id, cast(:number as uuid), 'IMPORT' from k
                            on conflict (office_id, contact_id) do nothing
                            returning id, contact_id
                        ), l as (
                            insert into leads (conversation_id, office_id, customer_name, purpose, property_type, districts, budget_max, notes)
                            select c.id, :office, r.name, r.purpose, r.type, r.districts, r.budget, r.notes
                            from c join k on k.id = c.contact_id join r on r.phone = k.wa_id
                        )
                        select count(*) from c""")
                .param("rows", write(people)).param("office", TenantContext.require()).param("all", allAgreed)
                .param("number", number == null ? null : number.toString())
                .query(Integer.class).single();
    }

    /** The office says this customer agreed to its messages. */
    void agreed(UUID conversation) {
        plans.require(PlanLimits.Feature.OLD_CUSTOMERS);
        int n = jdbc.sql("update contacts set may_write = true where id = (select contact_id from conversations where id = ?)").param(conversation).update();
        if (n == 0) throw ApiException.notFound("no_customer", "العميل غير موجود");
    }

    private static String need(CustomerRow r) {
        List<String> parts = new ArrayList<>();
        if (r.type() != null) parts.add(r.type());
        if (r.purpose() != null) parts.add(Purpose.valueOf(r.purpose()).looking);
        if (r.districts() != null) parts.add("في " + r.districts());
        if (r.budget() != null) parts.add("حتى " + Money.riyals(r.budget()));
        return String.join(" ", parts);
    }

    private String write(Object o) {
        try {
            return json.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
