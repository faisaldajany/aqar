-- What an office wrote about its properties (names, districts, descriptions), in another language. The key is the text itself,
-- so a name that changes is simply not in here yet, and a district is translated once for every property in it.
create table names (
    office_id  uuid        not null references offices (id),
    lang       text        not null check (lang ~ '^[a-z]{2}$'),
    source_key text        generated always as (md5(source)) stored,
    source     text        not null,
    words      text        not null,
    by_office  boolean     not null default false, -- corrected by the office, so never written over
    created_at timestamptz not null default now(),
    primary key (office_id, lang, source_key)
);
alter table names enable row level security;
alter table names force row level security;
create policy tenant_isolation on names using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on names to waslah_app;
