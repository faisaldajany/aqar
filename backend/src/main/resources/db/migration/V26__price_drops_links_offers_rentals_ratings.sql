-- Price drops: what the price was, when it dropped, and when the customers who saw it were told.
alter table listings
    add column previous_price    numeric(14,2),
    add column price_dropped_at  timestamptz,
    add column price_alerted_at  timestamptz;
alter table offices add column auto_price_drop_since timestamptz;
-- A customer may hear about a listing twice: when it is new, and when its price drops.
alter table listing_alerts add column kind text not null default 'NEW' check (kind in ('NEW', 'PRICE'));
alter table listing_alerts drop constraint listing_alerts_listing_id_conversation_id_key;
alter table listing_alerts add constraint listing_alerts_once unique (listing_id, conversation_id, kind);

-- A public page for one listing. Outside row-level security (the visitor has no office); it holds no customer data, and
-- the listing itself is still read as its office.
create table listing_links (
    code        text        primary key,
    office_id   uuid        not null references offices (id),
    listing_id  uuid        not null unique references listings (id) on delete cascade,
    views       int         not null default 0,
    clicks      int         not null default 0,
    created_at  timestamptz not null default now()
);
create index listing_links_office_idx on listing_links (office_id);
grant select, insert, update, delete on listing_links to waslah_app;

-- A property someone wants the office to sell or rent out, collected by the agent in the chat.
create table property_offers (
    id               uuid primary key default gen_random_uuid(),
    office_id        uuid        not null references offices (id),
    conversation_id  uuid        not null references conversations (id),
    owner_name       text,
    purpose          text        check (purpose in ('SALE', 'RENT')),
    property_type    text,
    district         text,
    price            numeric(14,2),
    area_sqm         numeric(10,2),
    rooms            int,
    details          text,
    status           text        not null default 'OPEN' check (status in ('OPEN', 'ACCEPTED', 'DISMISSED')),
    listing_id       uuid        references listings (id) on delete set null,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now()
);
create unique index property_offers_open_idx on property_offers (conversation_id) where status = 'OPEN';
create index property_offers_office_idx on property_offers (office_id, status, created_at desc);

-- The photos sent with an offer. Meta deletes what customers send after a few days, so they are fetched soon after.
create table offer_photos (
    id            uuid primary key default gen_random_uuid(),
    office_id     uuid        not null references offices (id),
    offer_id      uuid        not null references property_offers (id) on delete cascade,
    message_id    uuid        not null unique,
    content_type  text,
    bytes         bytea,                                    -- null: could not be fetched
    created_at    timestamptz not null default now()
);
create index offer_photos_offer_idx on offer_photos (offer_id, created_at);

-- Rent contracts the office follows, to remind the tenant and the owner before they end.
create table rentals (
    id                  uuid primary key default gen_random_uuid(),
    office_id           uuid        not null references offices (id),
    title               text        not null,
    tenant_name         text        not null,
    tenant_phone        text        not null check (tenant_phone ~ '^9665[0-9]{8}$'),
    owner_name          text,
    owner_phone         text        check (owner_phone is null or owner_phone ~ '^9665[0-9]{8}$'),
    ends_on             date        not null,
    annual_rent         numeric(14,2),
    remind_days         int         not null default 60 check (remind_days between 7 and 180),
    tenant_reminded_at  timestamptz,
    owner_reminded_at   timestamptz,
    last_error          text,
    ended_at            timestamptz,
    created_at          timestamptz not null default now()
);
create index rentals_due_idx on rentals (office_id, ends_on) where ended_at is null;

-- Calls nobody answered, reported by the office's phone or phone system through its private address.
alter table offices add column missed_call_secret text;
create table missed_calls (
    id               uuid primary key default gen_random_uuid(),
    office_id        uuid        not null references offices (id),
    conversation_id  uuid        references conversations (id),
    sent             boolean     not null,
    error            text,
    created_at       timestamptz not null default now()
);
create index missed_calls_office_idx on missed_calls (office_id, created_at desc);

do $$
declare t text;
begin
    foreach t in array array['property_offers', 'offer_photos', 'rentals', 'missed_calls'] loop
        execute format('alter table %I enable row level security', t);
        execute format('alter table %I force row level security', t);
        execute format('create policy tenant_isolation on %I using (office_id = app_current_office()) with check (office_id = app_current_office())', t);
        execute format('grant select, insert, update, delete on %I to waslah_app', t);
    end loop;
end $$;

-- The customer's rating of a viewing, from their answer to the message after it.
alter table bookings
    add column rating             smallint check (rating between 1 and 5),
    add column rating_note        text,
    add column rated_at           timestamptz,
    add column rating_message_id  uuid;

alter table wa_templates drop constraint if exists wa_templates_kind_check;
alter table wa_templates add constraint wa_templates_kind_check
    check (kind in ('HANDOFF', 'REMINDER', 'FOLLOWUP', 'REPORT', 'NEW_LISTING', 'CHECKIN', 'OWNER_REPORT', 'PRICE_DROP', 'MISSED_CALL', 'RENEWAL'));
