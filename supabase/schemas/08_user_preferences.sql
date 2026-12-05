create table public.user_preferences (
  user_id uuid not null primary key references auth.users(id) on delete cascade,
  content_preferences jsonb not null default '{}'::jsonb,
  content_updated_at timestamp with time zone not null default now(),
  recommendation_preferences jsonb not null default '{}'::jsonb,
  recommendation_updated_at timestamp with time zone not null default now(),
  updated_at timestamp with time zone not null default now()
);

create trigger set_user_preferences_updated_at
before update on public.user_preferences
for each row
execute function public.set_updated_at();

alter table public.user_preferences enable row level security;

create policy "Users can view their own user_preferences"
on public.user_preferences
for select
to authenticated
using ((( select auth.uid() as uid) = user_id));

create policy "Users can insert their own user_preferences"
on public.user_preferences
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can update their own user_preferences"
on public.user_preferences
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can delete their own user_preferences"
on public.user_preferences
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));
