create table public.profiles (
  id uuid not null primary key references auth.users(id) on delete cascade,
  username text not null unique,
  tmdb_account_id integer,
  tmdb_username text,
  tmdb_avatar_path text,
  tmdb_connected_at timestamp with time zone,
  tmdb_last_sync_at timestamp with time zone,
  created_at timestamp with time zone default now()
);

alter table public.profiles enable row level security;

create policy "Enable read access for all users"
on public.profiles
for select
to anon, authenticated
using (true);

create policy "Users can insert their own profile"
on public.profiles
for insert
to authenticated
with check ((( SELECT auth.uid() AS uid) = id));

create policy "Users can update their own profile"
on public.profiles
for update
to authenticated
using ((( SELECT auth.uid() AS uid) = id))
with check ((( SELECT auth.uid() AS uid) = id));
