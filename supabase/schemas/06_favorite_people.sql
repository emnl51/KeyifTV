create table public.favorite_people (
  user_id uuid not null references auth.users(id) on delete cascade,
  person_id integer not null,
  name text not null,
  role text not null default 'Yönetmen / Oyuncu',
  profile_path text,
  added_at timestamp with time zone not null default now(),
  updated_at timestamp with time zone not null default now(),
  deleted_at timestamp with time zone,
  primary key (user_id, person_id)
);

create trigger set_favorite_people_updated_at
before update on public.favorite_people
for each row
execute function public.set_updated_at();

create index favorite_people_user_updated_idx
on public.favorite_people (user_id, updated_at desc);

alter table public.favorite_people enable row level security;

create policy "Users can view their own favorite_people"
on public.favorite_people
for select
to authenticated
using ((( select auth.uid() as uid) = user_id));

create policy "Users can insert their own favorite_people"
on public.favorite_people
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can update their own favorite_people"
on public.favorite_people
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can delete their own favorite_people"
on public.favorite_people
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));
