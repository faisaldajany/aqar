-- The operator console can delete an office with everything it owns. The application role could not delete from
-- some of the office's tables (users, phone routes, setup state, support messages, …): allow it on every table
-- that carries an office_id, and on the two that hang off users. ops_audit stays append-only.
do $$
declare t text;
begin
    for t in select c.table_name from information_schema.columns c
             join information_schema.tables tb on tb.table_schema = c.table_schema and tb.table_name = c.table_name
             where c.table_schema = 'public' and c.column_name = 'office_id' and tb.table_type = 'BASE TABLE'
               and c.table_name <> 'ops_audit'
    loop
        execute format('grant delete on %I to waslah_app', t);
    end loop;
end $$;

grant delete on password_resets, email_confirmations to waslah_app;
