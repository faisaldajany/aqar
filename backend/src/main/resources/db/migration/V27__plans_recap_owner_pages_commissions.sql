-- Each plan now carries features, not only limits. An office that has already paid keeps everything it had.
alter table offices add column full_features boolean not null default false;
-- Conversations before this moment were part of the free trial: they never count against a paid plan's month.
alter table offices add column counted_from timestamptz;
-- The weekly email about what Hidaa did.
alter table offices add column recap_enabled boolean not null default true;
-- What the office charges on a deal, in percent of its value; each marketer's share is a percent of that.
alter table offices add column commission_percent numeric(5,2) not null default 2.5 check (commission_percent between 0 and 100);

-- The table forces row-level security on its owner too, and a managed database's owner is not a superuser.
alter table offices no force row level security;
update offices set full_features = true where paid_until is not null;
alter table offices force row level security;

alter table marketers add column commission_percent numeric(5,2) check (commission_percent between 0 and 100);

create table weekly_recaps (
    office_id   uuid        not null references offices (id),
    week        date        not null,
    created_at  timestamptz not null default now(),
    primary key (office_id, week)
);

-- What was agreed for a deal, when it differs from the percents, and when the marketer was paid. The deal itself is the lead.
create table deal_commissions (
    conversation_id  uuid          primary key references conversations (id),
    office_id        uuid          not null references offices (id),
    marketer_id      uuid          references marketers (id),
    commission       numeric(14,2) check (commission >= 0),
    share            numeric(14,2) check (share >= 0),
    paid_at          timestamptz,
    updated_at       timestamptz   not null default now()
);

do $$
declare t text;
begin
    foreach t in array array['weekly_recaps', 'deal_commissions'] loop
        execute format('alter table %I enable row level security', t);
        execute format('alter table %I force row level security', t);
        execute format('create policy tenant_isolation on %I using (office_id = app_current_office()) with check (office_id = app_current_office())', t);
        execute format('grant select, insert, update, delete on %I to waslah_app', t);
    end loop;
end $$;

-- Visits that came from the code on the property's sign.
alter table listing_links add column scans int not null default 0;

-- A property owner's private page. Outside row-level security like listing_links: the owner has no login. The code is long
-- enough not to be guessed, and the office can replace it.
create table owner_links (
    code            text        primary key,
    office_id       uuid        not null references offices (id),
    owner_phone     text        not null,
    last_viewed_at  timestamptz,
    created_at      timestamptz not null default now(),
    unique (office_id, owner_phone)
);
grant select, insert, update, delete on owner_links to waslah_app;
