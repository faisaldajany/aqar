-- 1. The property's owner decides a bid on WhatsApp. owner_wamid is the message they were asked in: a press of its button
-- answers that bid and no other. owner_asked_amount is what they saw; a bid that changed since is asked again.
alter table listing_bids
    add column owner_phone        text,
    add column owner_wamid        text,
    add column owner_asked_at     timestamptz,
    add column owner_asked_amount numeric(14,2),
    add column owner_answer       text check (owner_answer in ('YES', 'NO', 'PRICE', 'ASKED_PRICE', 'OTHER')),
    add column owner_price        numeric(14,2),
    add column owner_answered_at  timestamptz,
    add column owner_settled_at   timestamptz;
create index listing_bids_owner_idx on listing_bids (office_id, owner_phone) where owner_phone is not null;
-- What the owner agreed to get and see. Off until the office turns it on.
alter table listings
    add column owner_bids    boolean not null default false,
    add column owner_reasons boolean not null default false;

-- 2. Why a customer who saw a property did not go ahead, in their own answer.
alter table bookings
    add column reason_asked_at   timestamptz,
    add column reason            text check (reason in ('PRICE', 'PLACE', 'HOME')),
    add column reason_message_id uuid,
    add column reasoned_at       timestamptz;
create index bookings_reason_idx on bookings (listing_id) where reason is not null;

-- 3. A tenant's answer to the renewal question.
alter table rentals
    add column tenant_answer      text check (tenant_answer in ('RENEW', 'LEAVE')),
    add column tenant_answered_at timestamptz,
    -- the ad made for whoever comes after them
    add column next_listing_id    uuid references listings (id) on delete set null;

alter table wa_templates drop constraint if exists wa_templates_kind_check;
alter table wa_templates add constraint wa_templates_kind_check
    check (kind in ('HANDOFF', 'REMINDER', 'FOLLOWUP', 'REPORT', 'NEW_LISTING', 'CHECKIN', 'OWNER_REPORT', 'PRICE_DROP', 'MISSED_CALL', 'RENEWAL', 'OWNER_BID', 'WHY_NOT'));
