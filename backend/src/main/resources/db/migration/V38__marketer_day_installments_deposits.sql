-- 1. The marketer's day, sent to them in the morning. Off until the office turns it on.
alter table offices add column marketer_day boolean not null default false;
alter table marketers add column day_sent_on date;

-- 2. The office's own numbers for an estimated instalment. No estimate is given while they are empty.
alter table offices
    add column finance_rate  numeric(5,2) check (finance_rate > 0 and finance_rate <= 30),
    add column finance_years int check (finance_years between 1 and 30),
    add column finance_down  int check (finance_down between 0 and 90);

-- 3. العربون agreed on a property. The money goes to the owner or the office; Hidaa only writes it down.
create table deposits (
    id               uuid primary key default gen_random_uuid(),
    office_id        uuid          not null references offices (id),
    listing_id       uuid          not null references listings (id) on delete cascade,
    conversation_id  uuid          not null references conversations (id),
    amount           numeric(14,2) not null check (amount > 0),
    price            numeric(14,2) not null,
    holder           text          not null check (holder in ('OWNER', 'OFFICE')),
    due_on           date          not null,
    status           text          not null default 'ASKED' check (status in ('ASKED', 'PAID', 'DONE', 'RETURNED', 'CANCELLED')),
    hid_listing      boolean       not null default false,
    warned_at        timestamptz,
    paid_at          timestamptz,
    closed_at        timestamptz,
    created_at       timestamptz   not null default now(),
    -- The brokerage law's limit: more than 5% is part of the price, not a عربون.
    check (amount <= price * 0.05)
);
create unique index deposits_live_idx on deposits (listing_id) where status in ('ASKED', 'PAID');
create index deposits_office_idx on deposits (office_id, created_at desc);
create index deposits_conversation_idx on deposits (conversation_id);
alter table deposits enable row level security;
alter table deposits force row level security;
create policy tenant_isolation on deposits using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on deposits to waslah_app;

alter table wa_templates drop constraint if exists wa_templates_kind_check;
alter table wa_templates add constraint wa_templates_kind_check
    check (kind in ('HANDOFF', 'REMINDER', 'FOLLOWUP', 'REPORT', 'NEW_LISTING', 'CHECKIN', 'OWNER_REPORT', 'PRICE_DROP', 'MISSED_CALL', 'RENEWAL', 'OWNER_BID', 'WHY_NOT', 'MARKETER_DAY'));
