-- One-time removal of the accounts created by live checks (@test.local), with their chat,
-- predictions and alert subscriptions. Admins are never removed.
delete from chat_messages where user_id in (select id from users where email like '%@test.local' and role = 'fan');
delete from predictions where user_id in (select id from users where email like '%@test.local' and role = 'fan');
delete from push_subscriptions where user_id in (select id from users where email like '%@test.local' and role = 'fan');
delete from users where email like '%@test.local' and role = 'fan';
