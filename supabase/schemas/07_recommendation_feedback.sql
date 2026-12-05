create table public.recommendation_feedback (
  user_id uuid not null references auth.users(id) on delete cascade,
  media_key text not null,
  media_id integer not null,
  media_type text not null check (media_type in ('movie','tv')),
  title text not null,
  action text not null check (action in ('boost','dismiss')),
  genre_ids integer[] not null default '{}',
  person_ids integer[] not null default '{}',
  updated_at timestamp with time zone not null default now(),
  deleted_at timestamp with time zone,
  primary key (user_id, media_key)
);

create trigger set_recommendation_feedback_updated_at
before update on public.recommendation_feedback
for each row
execute function public.set_updated_at();

create index recommendation_feedback_user_updated_idx
on public.recommendation_feedback (user_id, updated_at desc);

alter table public.recommendation_feedback enable row level security;

create policy "Users can view their own recommendation_feedback"
on public.recommendation_feedback
for select
to authenticated
using ((( select auth.uid() as uid) = user_id));

create policy "Users can insert their own recommendation_feedback"
on public.recommendation_feedback
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can update their own recommendation_feedback"
on public.recommendation_feedback
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can delete their own recommendation_feedback"
on public.recommendation_feedback
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));
