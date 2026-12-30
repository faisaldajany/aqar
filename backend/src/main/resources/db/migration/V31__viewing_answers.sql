-- «جاي» or «أبي وقت ثاني» under a viewing's reminder.
alter table bookings
    add column coming_at          timestamptz,
    add column change_asked_at    timestamptz,
    add column answer_message_id  uuid;
