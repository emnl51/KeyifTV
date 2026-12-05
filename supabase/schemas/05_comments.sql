create table public.comments (
  id uuid not null default gen_random_uuid() primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  author_name text not null,
  media_id integer not null,
  type text not null check (type in ('movie','tv')),
  body text not null check (char_length(body) >= 2 and char_length(body) <= 1000),
  is_spoiler boolean not null default false,
  created_at timestamp with time zone not null default now(),
  updated_at timestamp with time zone not null default now()
);

create trigger set_comments_updated_at
before update on public.comments
for each row
execute function public.set_updated_at();

create index comments_media_created_idx
on public.comments (type, media_id, created_at desc);

alter table public.comments enable row level security;

create policy "Anyone can read comments"
on public.comments
for select
to anon, authenticated
using (true);

create policy "Authenticated users can insert comments"
on public.comments
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can update their own comments"
on public.comments
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can delete their own comments"
on public.comments
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));
