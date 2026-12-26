create table users (
  id text primary key,
  email text not null unique,
  password_hash text not null,
  name text not null,
  role text not null check (role in ('fan','admin')),
  created_at timestamptz not null default now()
);
create table matches (
  id text primary key,
  team_a text not null,
  team_b text not null,
  status text not null,
  game_no int not null default 1,
  last_seq bigint not null default 0
);
create table balls (
  match_id text not null references matches(id),
  seq bigint not null,
  game_no int not null,
  innings int not null,
  over_no int not null,
  ball_in_over int not null,
  striker text not null,
  non_striker text not null,
  bowler text not null,
  bat_runs int not null,
  extra_runs int not null,
  extra_type text,
  wicket_type text,
  player_out text,
  created_at timestamptz not null default now(),
  unique (match_id, seq)
);
create index balls_game on balls (match_id, game_no, innings, seq);
create table commentary (
  match_id text not null,
  seq bigint not null,
  text text not null,
  source text not null,
  unique (match_id, seq)
);
create table predictions (
  match_id text not null references matches(id),
  game_no int not null,
  innings int not null,
  over_no int not null,
  user_id text not null references users(id),
  bucket text not null,
  points int not null default 0,
  status text not null default 'pending',
  unique (match_id, game_no, innings, over_no, user_id)
);
create table chat_messages (
  id bigserial primary key,
  match_id text not null references matches(id),
  user_id text not null references users(id),
  text text not null,
  created_at timestamptz not null default now()
);
create index chat_recent on chat_messages (match_id, id desc);
insert into matches (id, team_a, team_b, status) values ('demo', 'Coastal Chargers', 'Highland Hawks', 'live');
