-- An office can connect several WhatsApp numbers (a branch, a marketer's own line). Each keeps its row for good, so
-- conversations stay tied to it after it is disconnected; only connected rows count.
alter table wa_accounts
    add column label            text check (label is null or length(label) between 1 and 40),
    -- New handoffs from customers of this number go to this marketer first.
    add column marketer_id      uuid references marketers (id),
    -- The number the daily report goes out from, and the one shown as the office's.
    add column is_main          boolean not null default false,
    add column disconnected_at  timestamptz;

-- A disconnected number can be connected again, here or by another office.
alter table wa_accounts drop constraint wa_accounts_phone_number_id_key;
create unique index wa_accounts_connected_phone_idx on wa_accounts (phone_number_id) where disconnected_at is null;
create unique index wa_accounts_one_main_idx on wa_accounts (office_id) where is_main and disconnected_at is null;

-- To know, across offices, whether a WhatsApp Business Account still has a connected number before unsubscribing it.
alter table wa_phone_routes add column waba_id text;
grant update on wa_phone_routes to waslah_app;

-- The number a customer first wrote to. wa_account_id is the one they wrote to last, where replies go out from.
alter table conversations add column first_wa_account_id uuid references wa_accounts (id);
create index conversations_first_account_idx on conversations (first_wa_account_id) where first_wa_account_id is not null;

-- These tables force row-level security on their owner too, and a managed database's owner is not a superuser: without
-- lifting it the updates below would quietly change nothing. One transaction, so no other session sees it lifted.
alter table wa_accounts no force row level security;
alter table conversations no force row level security;

update wa_accounts a set is_main = true
where a.id = (select b.id from wa_accounts b where b.office_id = a.office_id order by b.connected_at desc, b.id limit 1);
update wa_phone_routes r set waba_id = a.waba_id from wa_accounts a where a.phone_number_id = r.phone_number_id;
update conversations set first_wa_account_id = wa_account_id where wa_account_id is not null;

alter table wa_accounts force row level security;
alter table conversations force row level security;
