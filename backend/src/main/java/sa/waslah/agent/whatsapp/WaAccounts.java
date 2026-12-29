package sa.waslah.agent.whatsapp;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * WhatsApp numbers connected by offices, plus the tenant-free webhook routing table. An office can have several; one of
 * them is its main number. A disconnected number keeps its row, without its token, so its conversations stay readable;
 * the lookups here only see connected ones.
 */
@Repository
public class WaAccounts {

    public record Account(UUID id, UUID officeId, String wabaId, String phoneNumberId, String accessTokenEnc) {
    }

    /** A connected number as the portal shows it. */
    public record Number(UUID id, String displayPhone, String verifiedName, String label, UUID marketerId, String marketer,
                         boolean main, boolean coexistence, Instant connectedAt, int templatesApproved, int customers30d,
                         Instant lastMessageAt) {
    }

    private static final String SELECT = "select id, office_id, waba_id, phone_number_id, access_token_enc from wa_accounts ";

    private final JdbcClient jdbc;
    private final TokenCipher cipher;

    public WaAccounts(JdbcClient jdbc, TokenCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    /** Runs without a tenant: only reads the routing table, which holds no customer data. */
    public Optional<UUID> officeForPhoneNumberId(String phoneNumberId) {
        return jdbc.sql("select office_id from wa_phone_routes where phone_number_id = ?")
                .param(phoneNumberId)
                .query(UUID.class)
                .optional();
    }

    /** Whether any office still has a connected number on this WhatsApp Business Account. */
    public boolean wabaInUse(String wabaId) {
        return jdbc.sql("select exists(select 1 from wa_phone_routes where waba_id = ?)").param(wabaId).query(Boolean.class).single();
    }

    /** Tenant-scoped (RLS). */
    public Optional<Account> byPhoneNumberId(String phoneNumberId) {
        return jdbc.sql(SELECT + "where phone_number_id = ? and disconnected_at is null").param(phoneNumberId)
                .query(WaAccounts::map).optional();
    }

    /** The number with this id while it is connected. */
    public Optional<Account> byId(UUID id) {
        if (id == null) return Optional.empty();
        return jdbc.sql(SELECT + "where id = ? and disconnected_at is null").param(id).query(WaAccounts::map).optional();
    }

    /** The office's main number. */
    public Optional<Account> main() {
        return jdbc.sql(SELECT + "where disconnected_at is null order by is_main desc, connected_at desc limit 1")
                .query(WaAccounts::map).optional();
    }

    /**
     * The number to send an approved template from: the conversation's own, or the main one when that was disconnected.
     * Free text has no such choice, since WhatsApp's 24-hour window belongs to the number the customer wrote to.
     */
    public Optional<Account> forTemplates(UUID conversationAccount) {
        return byId(conversationAccount).or(this::main);
    }

    public List<Account> connected() {
        return jdbc.sql(SELECT + "where disconnected_at is null order by connected_at").query(WaAccounts::map).list();
    }

    public int count() {
        return jdbc.sql("select count(*) from wa_accounts where disconnected_at is null").query(Integer.class).single();
    }

    public List<Number> numbers() {
        return jdbc.sql("""
                        select a.id, a.display_phone, a.verified_name, a.label, m.id, m.name, a.is_main, a.coexistence, a.connected_at,
                               (select count(distinct t.kind) from wa_templates t where t.wa_account_id = a.id and t.status = 'APPROVED'),
                               (select count(*) from conversations c where c.wa_account_id = a.id
                                       and c.last_inbound_at > now() - interval '30 days'),
                               (select max(c.last_inbound_at) from conversations c where c.wa_account_id = a.id)
                        from wa_accounts a left join marketers m on m.id = a.marketer_id and m.active
                        where a.disconnected_at is null order by a.is_main desc, a.connected_at""")
                .query((rs, n) -> new Number(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getObject(5, UUID.class), rs.getString(6), rs.getBoolean(7), rs.getBoolean(8),
                        rs.getTimestamp(9).toInstant(), rs.getInt(10), rs.getInt(11),
                        rs.getTimestamp(12) == null ? null : rs.getTimestamp(12).toInstant()))
                .list();
    }

    public WhatsAppClient.Credentials credentials(Account a) {
        return new WhatsAppClient.Credentials(a.phoneNumberId(), cipher.decrypt(a.accessTokenEnc()));
    }

    /**
     * Must run inside a tenant transaction. A number this office had before takes its old row back, with its
     * conversations. Fails with a unique violation if another office has the number connected.
     */
    public UUID save(UUID officeId, String wabaId, String phoneNumberId, String displayPhone, String verifiedName,
                     String accessToken, boolean coexistence) {
        boolean first = main().isEmpty();
        Optional<UUID> before = jdbc.sql("""
                        select id from wa_accounts where phone_number_id = ?
                        order by (disconnected_at is null) desc, connected_at desc limit 1""")
                .param(phoneNumberId).query(UUID.class).optional();
        UUID id = before.orElseGet(UUID::randomUUID);
        if (before.isPresent()) {
            jdbc.sql("""
                    update wa_accounts set waba_id = ?, display_phone = ?, verified_name = ?, access_token_enc = ?, coexistence = ?,
                        connected_at = case when disconnected_at is null then connected_at else now() end,
                        disconnected_at = null, status = 'connected', is_main = is_main or ?
                    where id = ?""")
                    .params(wabaId, displayPhone, verifiedName, cipher.encrypt(accessToken), coexistence, first, id).update();
        } else {
            jdbc.sql("""
                    insert into wa_accounts (id, office_id, waba_id, phone_number_id, display_phone, verified_name,
                                             access_token_enc, coexistence, is_main)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                    .params(id, officeId, wabaId, phoneNumberId, displayPhone, verifiedName, cipher.encrypt(accessToken), coexistence, first)
                    .update();
        }
        jdbc.sql("""
                insert into wa_phone_routes (phone_number_id, office_id, waba_id) values (?, ?, ?)
                on conflict (phone_number_id) do update set waba_id = excluded.waba_id
                where wa_phone_routes.office_id = excluded.office_id""")
                .params(phoneNumberId, officeId, wabaId)
                .update();
        return id;
    }

    /** What the office calls the number, and whose it is. */
    public void describe(UUID id, String label, UUID marketerId) {
        jdbc.sql("update wa_accounts set label = ?, marketer_id = ?::uuid where id = ? and disconnected_at is null")
                .params(label, marketerId, id).update();
    }

    /** Must run inside a transaction. */
    public void makeMain(UUID id) {
        jdbc.sql("update wa_accounts set is_main = false where is_main").update();
        jdbc.sql("update wa_accounts set is_main = true where id = ? and disconnected_at is null").param(id).update();
    }

    /** Must run inside a transaction. The token is erased, its webhooks stop being ours, and another number becomes the main one. */
    public void disconnect(Account a) {
        jdbc.sql("delete from wa_phone_routes where phone_number_id = ? and office_id = ?").params(a.phoneNumberId(), a.officeId()).update();
        jdbc.sql("""
                update wa_accounts set disconnected_at = now(), status = 'disconnected', is_main = false, access_token_enc = ''
                where id = ?""").param(a.id()).update();
        main().ifPresent(m -> makeMain(m.id()));
    }

    private static Account map(ResultSet rs, int n) throws SQLException {
        return new Account(
                rs.getObject("id", UUID.class),
                rs.getObject("office_id", UUID.class),
                rs.getString("waba_id"),
                rs.getString("phone_number_id"),
                rs.getString("access_token_enc"));
    }
}
