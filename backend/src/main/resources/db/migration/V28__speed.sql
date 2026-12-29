-- 1. What a marketer may see. The rules of V25 as functions the planner does not look inside: written out, they made it
--    expect a scan of every conversation in every query (also for the owner and the agent, whom they do not limit), and
--    spend a quarter of a second preparing for it. The rules are the same, checked per row, each by index.
create function marketer_sees_conversation(conv uuid, assigned uuid) returns boolean
    language plpgsql stable parallel safe cost 5 as $$
declare me uuid := app_current_marketer();
begin
    return me is null or assigned = me
        or (assigned is null and exists (select 1 from handoffs h where h.conversation_id = conv and h.marketer_id = me))
        or exists (select 1 from bookings b where b.conversation_id = conv and b.marketer_id = me);
end $$;
create function marketer_sees_chat(conv uuid) returns boolean
    language plpgsql stable parallel safe cost 5 as $$
begin
    return app_current_marketer() is null or exists (select 1 from conversations c where c.id = conv);
end $$;
create function marketer_sees_contact(contact uuid) returns boolean
    language plpgsql stable parallel safe cost 5 as $$
begin
    return app_current_marketer() is null
        or exists (select 1 from conversations c where c.contact_id = contact and c.office_id = app_current_office());
end $$;

alter policy marketer_scope on conversations using (marketer_sees_conversation(id, assigned_marketer_id));
alter policy marketer_scope on messages using (marketer_sees_chat(conversation_id));
alter policy marketer_scope on leads using (marketer_sees_chat(conversation_id));
alter policy marketer_scope on contacts using (marketer_sees_contact(id));

-- 2. Looked up by conversation on every message or page, and read whole until now.
create index agent_runs_conversation_idx on agent_runs (conversation_id, created_at);
create index bookings_conversation_idx on bookings (conversation_id);
create index handoffs_conversation_idx on handoffs (conversation_id);
create index bookings_listing_created_idx on bookings (listing_id, created_at);
create index conversations_created_idx on conversations (office_id, created_at);

-- 3. Which customers saw which listing: one row for each pair, kept by a trigger as the agent's runs are saved. Before,
--    every page that counts them opened the JSON of every run.
create table listing_views (
    office_id        uuid        not null references offices (id),
    listing_id       uuid        not null references listings (id) on delete cascade,
    conversation_id  uuid        not null references conversations (id),
    first_shown_at   timestamptz,                         -- in the agent's search results
    last_shown_at    timestamptz,
    last_card_at     timestamptz,                         -- its photos or location sent
    primary key (listing_id, conversation_id)
);
create index listing_views_office_idx on listing_views (office_id, last_shown_at);
create index listing_views_conversation_idx on listing_views (conversation_id);
alter table listing_views enable row level security;
alter table listing_views force row level security;
create policy tenant_isolation on listing_views using (office_id = app_current_office()) with check (office_id = app_current_office());
grant select, insert, update, delete on listing_views to waslah_app;

-- The listings in one run's tool calls: (listing, whether it was a card).
create function listings_in_run(calls jsonb) returns table (listing uuid, card boolean)
    language sql immutable as $$
    select distinct (x.value->>'id')::uuid, false
    from jsonb_array_elements(calls) t, jsonb_array_elements(coalesce(t.value->'result'->'listings', '[]')) x
    where t.value->>'name' = 'search_listings' and x.value->>'id' ~ '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$'
    union all
    select distinct (t.value->'args'->>'listing_id')::uuid, true
    from jsonb_array_elements(calls) t
    where t.value->>'name' = 'send_listing_card' and t.value->'args'->>'listing_id' ~ '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$'
      and (coalesce((t.value->'result'->>'photos_sent')::int, 0) > 0 or t.value->'result'->>'sent_location' = 'true')
$$;

create function note_listing_views() returns trigger language plpgsql as $$
begin
    insert into listing_views as v (office_id, listing_id, conversation_id, first_shown_at, last_shown_at, last_card_at)
    select new.office_id, l.id, new.conversation_id,
           case when bool_or(not r.card) then new.created_at end, case when bool_or(not r.card) then new.created_at end,
           case when bool_or(r.card) then new.created_at end
    from listings_in_run(new.tool_calls) r join listings l on l.id = r.listing and l.office_id = new.office_id
    group by l.id
    order by l.id
    on conflict (listing_id, conversation_id) do update set
        first_shown_at = least(v.first_shown_at, excluded.first_shown_at),
        last_shown_at  = greatest(v.last_shown_at, excluded.last_shown_at),
        last_card_at   = greatest(v.last_card_at, excluded.last_card_at);
    return null;
end $$;
create trigger agent_runs_listing_views after insert on agent_runs
    for each row when (new.tool_calls <> '[]'::jsonb) execute function note_listing_views();

-- What was saved before this. Row-level security is forced on the owner too, so it is lifted for this one statement.
alter table agent_runs no force row level security;
alter table listings no force row level security;
alter table listing_views no force row level security;
insert into listing_views (office_id, listing_id, conversation_id, first_shown_at, last_shown_at, last_card_at)
select l.office_id, l.id, a.conversation_id, min(a.created_at) filter (where not r.card), max(a.created_at) filter (where not r.card),
       max(a.created_at) filter (where r.card)
from agent_runs a cross join lateral listings_in_run(a.tool_calls) r join listings l on l.id = r.listing and l.office_id = a.office_id
where a.tool_calls <> '[]'::jsonb
group by l.office_id, l.id, a.conversation_id;
alter table agent_runs force row level security;
alter table listings force row level security;
alter table listing_views force row level security;
