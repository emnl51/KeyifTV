create table public.watchlist (
  user_id uuid not null references auth.users(id) on delete cascade,
  id integer not null,
  type text not null check (type in ('movie','tv')),
  adult boolean not null default false,
  backdrop_path text,
  poster_path text,
  release_date date not null,
  title text not null,
  vote_average numeric(4,1) not null default 0,
  user_rating numeric(3,1),
  source text default 'local',
  created_at timestamp with time zone not null default now(),
  primary key (user_id, id, type)
);

alter table public.watchlist enable row level security;

create policy "Users can view their own watchlist"
on public.watchlist
for select
to authenticated
using ((( SELECT auth.uid() AS uid) = user_id));

create policy "Users can insert their own watchlist"
on public.watchlist
for insert
to authenticated
with check ((( SELECT auth.uid() AS uid) = user_id));

create policy "Users can update their own watchlist"
on public.watchlist
for update
to authenticated
using ((( SELECT auth.uid() AS uid) = user_id))
with check ((( SELECT auth.uid() AS uid) = user_id));

create policy "Users can delete their own watchlist"
on public.watchlist
for delete
to authenticated
using ((( SELECT auth.uid() AS uid) = user_id));
