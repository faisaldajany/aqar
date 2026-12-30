-- Where a chat began. IMPORT: a customer from the office's old list, who has not written yet; STAFF: one of its marketers
-- talking to the assistant. Only CHAT counts as a customer who wrote.
alter table conversations add column origin text not null default 'CHAT' check (origin in ('CHAT', 'IMPORT', 'STAFF'));

-- Someone who never wrote to the office may be messaged only if the office says they agreed. Whoever wrote may be.
alter table contacts add column may_write boolean not null default true;
