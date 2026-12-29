-- How Saudi offices state a price:
--   FIXED  سعر     an asking price
--   BID    السوم   open to bids: price is the bid reached so far, and a customer bids over it (sales only)
--   FINAL  الحد    the owner's last price, not lower
alter table listings
    add column price_type   text          not null default 'FIXED' check (price_type in ('FIXED', 'BID', 'FINAL')),
    add column limit_price  numeric(14,2) check (limit_price > 0),   -- BID: the owner's حد, for the office only
    add constraint listings_bid_is_a_sale check (price_type <> 'BID' or purpose = 'SALE');
alter table property_offers add column price_type text check (price_type in ('FIXED', 'BID', 'FINAL'));

-- What customers bid in the chat. A bid becomes the listing's price when the office accepts it.
create table listing_bids (
    id               uuid primary key default gen_random_uuid(),
    office_id        uuid          not null references offices (id),
    listing_id       uuid          not null references listings (id) on delete cascade,
    conversation_id  uuid          not null references conversations (id),
    amount           numeric(14,2) not null check (amount > 0),
    status           text          not null default 'PENDING' check (status in ('PENDING', 'ACCEPTED', 'REJECTED', 'OUTBID')),
    created_at       timestamptz   not null default now(),
    decided_at       timestamptz
);
create unique index listing_bids_pending_idx on listing_bids (listing_id, conversation_id) where status = 'PENDING';
create index listing_bids_office_idx on listing_bids (office_id, created_at desc) where status = 'PENDING';
create index listing_bids_conversation_idx on listing_bids (conversation_id);
alter table listing_bids enable row level security;
alter table listing_bids force row level security;
create policy tenant_isolation on listing_bids using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on listing_bids to waslah_app;
