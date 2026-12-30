-- The marketer's own chat with Hidaa on the office's number, where they may change listings: the office turns it on for each.
alter table marketers add column assistant boolean not null default false;

-- The chat message a photo came from, so it is not added twice.
alter table listing_photos add column message_id uuid;
create index listing_photos_message_idx on listing_photos (message_id) where message_id is not null;
