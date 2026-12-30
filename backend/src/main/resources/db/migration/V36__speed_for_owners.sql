-- 1. What a marketer's login may see was asked again for every row, for owners too, whose answer is always yes: 6,000
-- customers cost 60 ms in every query that touched them. The (select …) is worked out once per query; only a marketer's
-- login goes on to the function.
alter policy marketer_scope on conversations using ((select app_current_marketer()) is null or marketer_sees_conversation(id, assigned_marketer_id));
alter policy marketer_scope on messages using ((select app_current_marketer()) is null or marketer_sees_chat(conversation_id));
alter policy marketer_scope on leads using ((select app_current_marketer()) is null or marketer_sees_chat(conversation_id));
alter policy marketer_scope on contacts using ((select app_current_marketer()) is null or marketer_sees_contact(id));

-- 2. The inbox asks for the latest first with silent chats last. An index in another order made it sort every chat to
-- show a hundred, every five seconds.
create index conversations_inbox_idx on conversations (office_id, last_message_at desc nulls last);
drop index conversations_recent_idx;

-- 3. The customers' page asks of every customer whether a person ever answered them, and read their whole chat to know.
create index messages_by_people_idx on messages (conversation_id) where sender = 'HUMAN';
