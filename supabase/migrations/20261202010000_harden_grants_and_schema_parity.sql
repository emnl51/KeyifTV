-- ============================================================================
-- Migration: Schema parity & least-privilege grants hardening (additive, safe)
-- Ensures migration history matches supabase/schemas/*, enables RLS on all
-- user tables, revokes overly broad anon grants from initial_diff, and scopes
-- anon SELECT on public.profiles strictly to (id, username).
-- Historical migrations are NEVER modified and user data is preserved.
-- ============================================================================

-- 0. Ensure public.set_updated_at() uses immutable empty search_path
create or replace function public.set_updated_at()
returns trigger
set search_path = ''
language plpgsql
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

-- 1. public.profiles additive columns & RLS
alter table public.profiles add column if not exists tmdb_account_id integer;
alter table public.profiles add column if not exists tmdb_username text;
alter table public.profiles add column if not exists tmdb_avatar_path text;
alter table public.profiles add column if not exists tmdb_connected_at timestamp with time zone;
alter table public.profiles add column if not exists tmdb_last_sync_at timestamp with time zone;

alter table public.profiles enable row level security;

-- 2. public.watchlist additive columns & missing UPDATE policy
alter table public.watchlist add column if not exists user_rating numeric(3,1);
alter table public.watchlist add column if not exists source text default 'local';

alter table public.watchlist enable row level security;

drop policy if exists "Users can update their own watchlist" on public.watchlist;
create policy "Users can update their own watchlist"
on public.watchlist
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

-- 3. public.histories RLS parity check
alter table public.histories enable row level security;

-- 4. public.ratings (idempotent creation + RLS)
create table if not exists public.ratings (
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

drop trigger if exists set_ratings_updated_at on public.ratings;
create trigger set_ratings_updated_at
before update on public.ratings
for each row
execute function public.set_updated_at();

create index if not exists ratings_user_updated_idx
on public.ratings (user_id, updated_at desc);

alter table public.ratings enable row level security;

drop policy if exists "Users can view their own ratings" on public.ratings;
create policy "Users can view their own ratings"
on public.ratings
for select
to authenticated
using ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can insert their own ratings" on public.ratings;
create policy "Users can insert their own ratings"
on public.ratings
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can update their own ratings" on public.ratings;
create policy "Users can update their own ratings"
on public.ratings
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can delete their own ratings" on public.ratings;
create policy "Users can delete their own ratings"
on public.ratings
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));

-- 5. public.comments (idempotent creation + RLS)
create table if not exists public.comments (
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

drop trigger if exists set_comments_updated_at on public.comments;
create trigger set_comments_updated_at
before update on public.comments
for each row
execute function public.set_updated_at();

create index if not exists comments_media_created_idx
on public.comments (type, media_id, created_at desc);

alter table public.comments enable row level security;

drop policy if exists "Anyone can read comments" on public.comments;
create policy "Anyone can read comments"
on public.comments
for select
to anon, authenticated
using (true);

drop policy if exists "Authenticated users can insert comments" on public.comments;
create policy "Authenticated users can insert comments"
on public.comments
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can update their own comments" on public.comments;
create policy "Users can update their own comments"
on public.comments
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can delete their own comments" on public.comments;
create policy "Users can delete their own comments"
on public.comments
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));

-- 6. public.favorite_people (idempotent creation + RLS)
create table if not exists public.favorite_people (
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

drop trigger if exists set_favorite_people_updated_at on public.favorite_people;
create trigger set_favorite_people_updated_at
before update on public.favorite_people
for each row
execute function public.set_updated_at();

create index if not exists favorite_people_user_updated_idx
on public.favorite_people (user_id, updated_at desc);

alter table public.favorite_people enable row level security;

drop policy if exists "Users can view their own favorite_people" on public.favorite_people;
create policy "Users can view their own favorite_people"
on public.favorite_people
for select
to authenticated
using ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can insert their own favorite_people" on public.favorite_people;
create policy "Users can insert their own favorite_people"
on public.favorite_people
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can update their own favorite_people" on public.favorite_people;
create policy "Users can update their own favorite_people"
on public.favorite_people
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can delete their own favorite_people" on public.favorite_people;
create policy "Users can delete their own favorite_people"
on public.favorite_people
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));

-- 7. public.recommendation_feedback (idempotent creation + RLS)
create table if not exists public.recommendation_feedback (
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

drop trigger if exists set_recommendation_feedback_updated_at on public.recommendation_feedback;
create trigger set_recommendation_feedback_updated_at
before update on public.recommendation_feedback
for each row
execute function public.set_updated_at();

create index if not exists recommendation_feedback_user_updated_idx
on public.recommendation_feedback (user_id, updated_at desc);

alter table public.recommendation_feedback enable row level security;

drop policy if exists "Users can view their own recommendation_feedback" on public.recommendation_feedback;
create policy "Users can view their own recommendation_feedback"
on public.recommendation_feedback
for select
to authenticated
using ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can insert their own recommendation_feedback" on public.recommendation_feedback;
create policy "Users can insert their own recommendation_feedback"
on public.recommendation_feedback
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can update their own recommendation_feedback" on public.recommendation_feedback;
create policy "Users can update their own recommendation_feedback"
on public.recommendation_feedback
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can delete their own recommendation_feedback" on public.recommendation_feedback;
create policy "Users can delete their own recommendation_feedback"
on public.recommendation_feedback
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));

-- 8. public.user_preferences (idempotent creation + RLS)
create table if not exists public.user_preferences (
  user_id uuid not null primary key references auth.users(id) on delete cascade,
  content_preferences jsonb not null default '{}'::jsonb,
  content_updated_at timestamp with time zone not null default now(),
  recommendation_preferences jsonb not null default '{}'::jsonb,
  recommendation_updated_at timestamp with time zone not null default now(),
  updated_at timestamp with time zone not null default now()
);

drop trigger if exists set_user_preferences_updated_at on public.user_preferences;
create trigger set_user_preferences_updated_at
before update on public.user_preferences
for each row
execute function public.set_updated_at();

alter table public.user_preferences enable row level security;

drop policy if exists "Users can view their own user_preferences" on public.user_preferences;
create policy "Users can view their own user_preferences"
on public.user_preferences
for select
to authenticated
using ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can insert their own user_preferences" on public.user_preferences;
create policy "Users can insert their own user_preferences"
on public.user_preferences
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can update their own user_preferences" on public.user_preferences;
create policy "Users can update their own user_preferences"
on public.user_preferences
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can delete their own user_preferences" on public.user_preferences;
create policy "Users can delete their own user_preferences"
on public.user_preferences
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));

-- 9. Least-privilege table & column grants
-- Revoke all blanket anon/public privileges inherited from initial_diff.sql
grant usage on schema public to anon, authenticated, service_role;

revoke all on table
  public.profiles,
  public.watchlist,
  public.histories,
  public.ratings,
  public.comments,
  public.favorite_people,
  public.recommendation_feedback,
  public.user_preferences
from public, anon;

-- Anonymous users may only read minimal display fields on profiles and public comments
grant select (id, username) on table public.profiles to anon;
grant select on table public.comments to anon;

-- Authenticated users retain RLS-enforced CRUD on their own rows
grant select, insert, update, delete on table
  public.profiles,
  public.watchlist,
  public.histories,
  public.ratings,
  public.comments,
  public.favorite_people,
  public.recommendation_feedback,
  public.user_preferences
to authenticated;

grant all on table
  public.profiles,
  public.watchlist,
  public.histories,
  public.ratings,
  public.comments,
  public.favorite_people,
  public.recommendation_feedback,
  public.user_preferences
to service_role;

grant usage, select on all sequences in schema public to authenticated, service_role;

-- Re-verify strict private isolation on TMDB credentials and helper functions
revoke all on schema private from public, anon, authenticated;
grant usage on schema private to service_role;
revoke all on table private.user_tmdb_credentials from public, anon, authenticated;
grant select, insert, update, delete on table private.user_tmdb_credentials to service_role;

revoke all on function public.get_tmdb_session_for_user(uuid) from public, anon, authenticated;
grant execute on function public.get_tmdb_session_for_user(uuid) to service_role;
revoke all on function public.upsert_tmdb_session_for_user(uuid, text) from public, anon, authenticated;
grant execute on function public.upsert_tmdb_session_for_user(uuid, text) to service_role;
revoke all on function public.delete_tmdb_session_for_user(uuid) from public, anon, authenticated;
grant execute on function public.delete_tmdb_session_for_user(uuid) to service_role;

notify pgrst, 'reload schema';

-- ============================================================================
-- ROLLBACK / RECOVERY INSTRUCTIONS (Run manually ONLY if needed):
-- To restore table-level anon SELECT on public.profiles without dropping data:
--   revoke select (id, username) on table public.profiles from anon;
--   grant select on table public.profiles to anon;
--   notify pgrst, 'reload schema';
-- Do NOT drop ratings, comments, favorite_people, recommendation_feedback, or
-- user_preferences in production as they hold user data.
-- ============================================================================
