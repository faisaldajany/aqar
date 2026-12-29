-- Telling customers about a new listing by itself: listings added from this moment on; null = off.
alter table offices add column auto_new_listing_since timestamptz;
-- When a listing's customers were told automatically (or there was nobody to tell).
alter table listings add column auto_alerted_at timestamptz;

-- The property's owner, and whether they get a weekly WhatsApp report on it. Kept out of the listing itself, so it is
-- never shown to customers or to a marketer's own login.
alter table listings
    add column owner_name    text,
    add column owner_phone   text,
    add column owner_weekly  boolean not null default false,
    add constraint listings_owner_phone_check check (owner_phone is null or owner_phone ~ '^[0-9]{8,15}$'),
    add constraint listings_owner_weekly_check check (not owner_weekly or owner_phone is not null);
create index listings_owner_phone_idx on listings (office_id, owner_phone) where owner_phone is not null;

-- One report per owner per week, covering all their properties with the office.
create table owner_reports (
    id           uuid primary key default gen_random_uuid(),
    office_id    uuid        not null references offices (id),
    owner_phone  text        not null,
    week         date        not null,                      -- the Sunday it belongs to
    status       text        not null check (status in ('SENDING', 'SENT', 'FAILED')),
    body         text        not null,
    error        text,
    created_at   timestamptz not null default now(),
    unique (office_id, owner_phone, week)
);
alter table owner_reports enable row level security;
alter table owner_reports force row level security;
create policy tenant_isolation on owner_reports
    using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on owner_reports to waslah_app;

alter table wa_templates drop constraint if exists wa_templates_kind_check;
alter table wa_templates add constraint wa_templates_kind_check
    check (kind in ('HANDOFF', 'REMINDER', 'FOLLOWUP', 'REPORT', 'NEW_LISTING', 'CHECKIN', 'OWNER_REPORT'));

-- A marketer's own login. The role existed already; now it is tied to the marketer whose customers it may see.
alter table users add column marketer_id uuid references marketers (id);
create unique index users_marketer_idx on users (marketer_id) where marketer_id is not null;
alter table password_resets drop constraint if exists password_resets_created_by_check;
alter table password_resets add constraint password_resets_created_by_check check (created_by in ('USER', 'OPERATOR', 'INVITE'));

-- While a marketer is signed in the connection carries app.marketer_id, and these policies narrow every query to their
-- own customers: assigned to them by the office, else handed off to them, or with a viewing booked with them. They add to
-- the office policies (restrictive), and do nothing when the setting is empty (the office, the agent, timed jobs).
create function app_current_marketer() returns uuid language sql stable as
$$ select nullif(current_setting('app.marketer_id', true), '')::uuid $$;

create policy marketer_scope on handoffs as restrictive
    using (app_current_marketer() is null or marketer_id = app_current_marketer()) with check (true);
create policy marketer_scope on bookings as restrictive
    using (app_current_marketer() is null or marketer_id = app_current_marketer()) with check (true);
create policy marketer_scope on conversations as restrictive
    using (app_current_marketer() is null
           or assigned_marketer_id = app_current_marketer()
           or (assigned_marketer_id is null
               and exists (select 1 from handoffs h where h.conversation_id = conversations.id and h.marketer_id = app_current_marketer()))
           or exists (select 1 from bookings b where b.conversation_id = conversations.id and b.marketer_id = app_current_marketer()))
    with check (true);
create policy marketer_scope on messages as restrictive
    using (app_current_marketer() is null or conversation_id in (select c.id from conversations c)) with check (true);
create policy marketer_scope on leads as restrictive
    using (app_current_marketer() is null or conversation_id in (select c.id from conversations c)) with check (true);
create policy marketer_scope on contacts as restrictive
    using (app_current_marketer() is null or id in (select c.contact_id from conversations c)) with check (true);
