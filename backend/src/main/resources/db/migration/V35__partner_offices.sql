-- Offices working together: what one shares, and what others ask of it. No customer of either is in these tables.

-- What an ad already shows of a listing the office chose to share, read by other offices: outside row-level security, so
-- only these columns ever leave the office. Kept true by the trigger below.
create table shared_listings (
    listing_id      uuid          primary key references listings (id) on delete cascade,
    office_id       uuid          not null references offices (id),
    share_percent   int           not null check (share_percent between 5 and 90),   -- of the commission, to the office that brings the customer
    title           text          not null,
    district        text          not null,
    property_type   text          not null,
    purpose         text          not null,
    price           numeric(14,2) not null,
    price_type      text          not null,
    area_sqm        numeric(10,2),
    rooms           int,
    license_expiry  date          not null,
    on_market       boolean       not null,
    owner_allows_at timestamptz   not null default now(),   -- the office said its contract with the owner lets others in
    shared_at       timestamptz   not null default now()
);
create index shared_listings_market_idx on shared_listings (shared_at desc) where on_market;
create index shared_listings_office_idx on shared_listings (office_id);
grant select, insert, update, delete on shared_listings to waslah_app;

create function follow_shared_listing() returns trigger language plpgsql as $$
begin
    update shared_listings set title = new.title, district = new.district, property_type = new.property_type, purpose = new.purpose,
           price = new.price, price_type = new.price_type, area_sqm = new.area_sqm, rooms = new.rooms, license_expiry = new.license_expiry,
           on_market = new.status = 'ACTIVE'
    where listing_id = new.id;
    return null;
end $$;
create trigger listings_follow_shared after update on listings for each row execute function follow_shared_listing();

-- «عندي عميل لعقارك». office_id owns the property; both offices see the row.
create table partner_requests (
    id                uuid primary key default gen_random_uuid(),
    office_id         uuid        not null references offices (id),
    asking_office_id  uuid        not null references offices (id) on delete cascade,
    listing_id        uuid        references listings (id) on delete set null,
    title             text        not null,
    district          text        not null,
    share_percent     int         not null,
    customers         int         not null,
    note              text,
    status            text        not null default 'PENDING' check (status in ('PENDING', 'ACCEPTED', 'REJECTED', 'CLOSED')),
    created_at        timestamptz not null default now(),
    decided_at        timestamptz,
    check (office_id <> asking_office_id)
);
create unique index partner_requests_once_idx on partner_requests (asking_office_id, listing_id) where status in ('PENDING', 'ACCEPTED');
create index partner_requests_owner_idx on partner_requests (office_id, created_at desc);
alter table partner_requests enable row level security;
alter table partner_requests force row level security;
create policy both_offices on partner_requests
    using (app_current_office() in (office_id, asking_office_id)) with check (app_current_office() in (office_id, asking_office_id));
grant select, insert, update, delete on partner_requests to waslah_app;
