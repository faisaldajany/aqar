-- 1. A customer who did not come is offered another time.
alter table bookings add column no_show_asked_at timestamptz, add column no_show_answered_at timestamptz;

-- 2. قائمة العائلة: a few properties on one page, for whoever decides with the customer. The code is looked up before the
-- office is known, so like listing_links this table is outside row-level security; what is on the list is inside it.
create table shortlists (
    code            text        primary key,
    office_id       uuid        not null references offices (id),
    conversation_id uuid        not null references conversations (id),
    created_at      timestamptz not null default now()
);
create index shortlists_conversation_idx on shortlists (conversation_id, created_at desc);
grant select, insert, update, delete on shortlists to waslah_app;
create table shortlist_items (
    code       text not null references shortlists (code) on delete cascade,
    office_id  uuid not null references offices (id),
    listing_id uuid not null references listings (id) on delete cascade,
    added_at   timestamptz not null default now(),
    primary key (code, listing_id)
);
create table shortlist_votes (
    code       text        not null,
    office_id  uuid        not null references offices (id),
    listing_id uuid        not null,
    voter_id   text        not null,
    voter      text        not null,
    liked      boolean     not null,
    created_at timestamptz not null default now(),
    primary key (code, listing_id, voter_id),
    foreign key (code, listing_id) references shortlist_items (code, listing_id) on delete cascade
);
alter table shortlist_items enable row level security;
alter table shortlist_items force row level security;
create policy tenant_isolation on shortlist_items using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on shortlist_items to waslah_app;
alter table shortlist_votes enable row level security;
alter table shortlist_votes force row level security;
create policy tenant_isolation on shortlist_votes using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on shortlist_votes to waslah_app;

-- 3. After the deal: thanks, a review and a word to their friends. Off until the office gives its Google link.
alter table offices add column review_url text, add column after_deal_since timestamptz;
alter table leads add column after_deal_at timestamptz;

-- 4. يوم مفتوح.
create table open_houses (
    id          uuid        primary key default gen_random_uuid(),
    office_id   uuid        not null references offices (id),
    listing_id  uuid        not null references listings (id) on delete cascade,
    starts_at   timestamptz not null,
    ends_at     timestamptz not null check (ends_at > starts_at),
    cancelled_at timestamptz,
    reminded_at timestamptz,
    created_at  timestamptz not null default now()
);
create index open_houses_office_idx on open_houses (office_id, starts_at desc);
create table open_house_guests (
    house_id          uuid        not null references open_houses (id) on delete cascade,
    office_id         uuid        not null references offices (id),
    conversation_id   uuid        not null references conversations (id),
    status            text        not null check (status in ('INVITED', 'FAILED', 'COMING', 'DECLINED')),
    error             text,
    answer_message_id uuid,
    created_at        timestamptz not null default now(),
    primary key (house_id, conversation_id)
);
create index open_house_guests_conversation_idx on open_house_guests (conversation_id);
alter table open_houses enable row level security;
alter table open_houses force row level security;
create policy tenant_isolation on open_houses using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on open_houses to waslah_app;
alter table open_house_guests enable row level security;
alter table open_house_guests force row level security;
create policy tenant_isolation on open_house_guests using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on open_house_guests to waslah_app;

-- 5. The brokerage contract with the property's owner.
alter table listings
    add column mediation_ends     date,
    add column mediation_warned   boolean not null default false,
    add column mediation_asked_at timestamptz,
    add column mediation_answer   text check (mediation_answer in ('RENEW', 'STOP'));

-- 6. Rent, one payment at a time. The money never passes here.
alter table rentals add column payments_per_year int check (payments_per_year in (1, 2, 4, 12));
create table rent_payments (
    id          uuid          primary key default gen_random_uuid(),
    office_id   uuid          not null references offices (id),
    rental_id   uuid          not null references rentals (id) on delete cascade,
    due_on      date          not null,
    amount      numeric(14,2) not null check (amount > 0),
    reminded_at timestamptz,
    claimed_at  timestamptz,
    claim_message_id uuid,
    warned_at   timestamptz,
    paid_at     timestamptz,
    unique (rental_id, due_on)
);
create index rent_payments_office_idx on rent_payments (office_id, due_on) where paid_at is null;
alter table rent_payments enable row level security;
alter table rent_payments force row level security;
create policy tenant_isolation on rent_payments using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on rent_payments to waslah_app;

-- 7. What a tenant says is broken.
create table maintenance (
    id              uuid        primary key default gen_random_uuid(),
    office_id       uuid        not null references offices (id),
    rental_id       uuid        not null references rentals (id) on delete cascade,
    conversation_id uuid        not null references conversations (id),
    details         text        not null,
    urgent          boolean     not null default false,
    status          text        not null default 'OPEN' check (status in ('OPEN', 'WORKING', 'DONE')),
    owner_told_at   timestamptz,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now()
);
create index maintenance_office_idx on maintenance (office_id, created_at desc);
alter table maintenance enable row level security;
alter table maintenance force row level security;
create policy tenant_isolation on maintenance using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on maintenance to waslah_app;

-- 8. A building and its units: one ad, many homes. The listing's price is its cheapest free unit.
alter table listings add column units_hid boolean not null default false;
create table listing_units (
    id         uuid          primary key default gen_random_uuid(),
    office_id  uuid          not null references offices (id),
    listing_id uuid          not null references listings (id) on delete cascade,
    name       text          not null,
    rooms      int,
    area_sqm   numeric(10,2),
    price      numeric(14,2) not null check (price > 0),
    status     text          not null default 'FREE' check (status in ('FREE', 'HELD', 'TAKEN')),
    position   int           not null default 0,
    unique (listing_id, name)
);
alter table listing_units enable row level security;
alter table listing_units force row level security;
create policy tenant_isolation on listing_units using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on listing_units to waslah_app;

alter table wa_templates drop constraint if exists wa_templates_kind_check;
alter table wa_templates add constraint wa_templates_kind_check
    check (kind in ('HANDOFF', 'REMINDER', 'FOLLOWUP', 'REPORT', 'NEW_LISTING', 'CHECKIN', 'OWNER_REPORT', 'PRICE_DROP', 'MISSED_CALL', 'RENEWAL', 'OWNER_BID', 'WHY_NOT', 'MARKETER_DAY',
                    'NO_SHOW', 'AFTER_DEAL', 'OPEN_HOUSE', 'MEDIATION', 'RENT_DUE', 'RENT_PAID', 'MAINTENANCE'));
