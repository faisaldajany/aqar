-- One public page with everything the office has on the market. Outside row-level security like listing_links (the visitor
-- has no office); it holds no customer data, and the listings are still read as their office.
create table office_pages (
    slug        text        primary key check (slug ~ '^[a-z0-9][a-z0-9-]{2,29}$'),
    office_id   uuid        not null unique references offices (id),
    views       int         not null default 0,
    clicks      int         not null default 0,
    created_at  timestamptz not null default now()
);
grant select, insert, update, delete on office_pages to waslah_app;
