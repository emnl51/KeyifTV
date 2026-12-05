create table public.ratings (
  user_id uuid not null references auth.users(id) on delete cascade,
  media_id integer not null,
  type text not null check (type in ('movie','tv')),
  rating numeric(3,1) not null check (rating >= 0.5 and rating <= 10.0),
  review text,
  title text not null,
  poster_path text,
  backdrop_path text,
  release_date date not null default current_date,
  vote_average numeric(4,1) not null default 0,
  adult boolean not null default false,
  synced_to_tmdb boolean not null default false,
  created_at timestamp with time zone not null default now(),
  updated_at timestamp with time zone not null default now(),
  primary key (user_id, media_id, type)
);

create trigger set_ratings_updated_at
before update on public.ratings
for each row
execute function public.set_updated_at();

create index ratings_user_updated_idx
on public.ratings (user_id, updated_at desc);

alter table public.ratings enable row level security;

create policy "Users can view their own ratings"
on public.ratings
for select
to authenticated
using ((( select auth.uid() as uid) = user_id));

create policy "Users can insert their own ratings"
on public.ratings
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can update their own ratings"
on public.ratings
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can delete their own ratings"
on public.ratings
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));
