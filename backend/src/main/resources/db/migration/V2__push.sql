create table push_subscriptions (
  endpoint text primary key,
  match_id text not null references matches(id),
  user_id text not null references users(id),
  created_at timestamptz not null default now()
);
