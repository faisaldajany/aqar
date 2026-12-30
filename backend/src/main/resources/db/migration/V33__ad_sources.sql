-- An ad or an account the office wants to measure, with a link of its own.
create table ad_sources (
    id           uuid primary key default gen_random_uuid(),
    office_id    uuid          not null references offices (id),
    code         text          not null unique,
    name         text          not null,
    opens        text          not null check (opens in ('WHATSAPP', 'PAGE')),
    cost         numeric(12,2) check (cost >= 0),
    archived_at  timestamptz,
    created_at   timestamptz   not null default now()
);
create index ad_sources_office_idx on ad_sources (office_id, created_at desc);
alter table ad_sources enable row level security;
alter table ad_sources force row level security;
create policy tenant_isolation on ad_sources using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on ad_sources to waslah_app;

-- The same link without its office's name or cost, for whoever clicks it (no office is known then).
create table ad_links (
    code       text primary key references ad_sources (code) on delete cascade,
    office_id  uuid not null references offices (id),
    clicks     int  not null default 0
);
grant select, insert, update, delete on ad_links to waslah_app;

-- The first ad a customer came from.
alter table conversations add column source_id uuid references ad_sources (id) on delete set null;
create index conversations_source_idx on conversations (source_id) where source_id is not null;
