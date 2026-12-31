-- What went wrong with the services Hidaa depends on (Meta, Gemini, Moyasar, email), one row for each kind of failure a day.
-- For the team, about no office and no customer, so it has no office_id and no row-level security.
create table outside_errors (
    service    text        not null,
    cause      text        not null check (cause in ('KEY', 'LIMIT', 'DOWN', 'REFUSED')),
    day        date        not null default current_date,
    detail     text        not null default '',
    times      int         not null default 1,
    first_at   timestamptz not null default now(),
    last_at    timestamptz not null default now(),
    told_at    timestamptz,
    primary key (service, cause, day)
);
grant select, insert, update, delete on outside_errors to waslah_app;
