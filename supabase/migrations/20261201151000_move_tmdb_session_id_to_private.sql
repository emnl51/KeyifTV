-- ============================================================================
-- Migration: Isolate tmdb_session_id out of public.profiles into
-- private.user_tmdb_credentials with RLS, least-privilege grants, and
-- service_role-only SECURITY DEFINER RPC access.
-- ============================================================================

-- 1. Create isolated private schema and credentials table
create schema if not exists private;

revoke all on schema private from public, anon, authenticated;
grant usage on schema private to service_role;

create table if not exists private.user_tmdb_credentials (
  user_id uuid not null primary key references auth.users(id) on delete cascade,
  tmdb_session_id text not null check (char_length(trim(tmdb_session_id)) > 0),
  created_at timestamp with time zone not null default now(),
  updated_at timestamp with time zone not null default now()
);

drop trigger if exists set_user_tmdb_credentials_updated_at on private.user_tmdb_credentials;
create trigger set_user_tmdb_credentials_updated_at
before update on private.user_tmdb_credentials
for each row
execute function public.set_updated_at();

-- 2. Enable RLS and lock down table grants (no anon or authenticated direct access)
alter table private.user_tmdb_credentials enable row level security;

revoke all on table private.user_tmdb_credentials from public, anon, authenticated;
grant select, insert, update, delete on table private.user_tmdb_credentials to service_role;

drop policy if exists "Users can view their own tmdb credentials" on private.user_tmdb_credentials;
create policy "Users can view their own tmdb credentials"
on private.user_tmdb_credentials
for select
to authenticated
using ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can insert their own tmdb credentials" on private.user_tmdb_credentials;
create policy "Users can insert their own tmdb credentials"
on private.user_tmdb_credentials
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can update their own tmdb credentials" on private.user_tmdb_credentials;
create policy "Users can update their own tmdb credentials"
on private.user_tmdb_credentials
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

drop policy if exists "Users can delete their own tmdb credentials" on private.user_tmdb_credentials;
create policy "Users can delete their own tmdb credentials"
on private.user_tmdb_credentials
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));

-- 3. Safely migrate existing tmdb_session_id rows before dropping the legacy column
do $$
declare
  v_has_column boolean;
  v_source_count bigint := 0;
  v_migrated_count bigint := 0;
begin
  select exists (
    select 1
      from information_schema.columns
     where table_schema = 'public'
       and table_name = 'profiles'
       and column_name = 'tmdb_session_id'
  ) into v_has_column;

  if v_has_column then
    select count(*)
      into v_source_count
      from public.profiles p
      join auth.users u on u.id = p.id
     where p.tmdb_session_id is not null
       and char_length(trim(p.tmdb_session_id)) > 0;

    insert into private.user_tmdb_credentials (user_id, tmdb_session_id, created_at, updated_at)
    select
      p.id,
      trim(p.tmdb_session_id),
      coalesce(p.tmdb_connected_at, p.created_at, now()),
      now()
    from public.profiles p
    join auth.users u on u.id = p.id
    where p.tmdb_session_id is not null
      and char_length(trim(p.tmdb_session_id)) > 0
    on conflict (user_id) do update
      set tmdb_session_id = excluded.tmdb_session_id,
          updated_at = now();

    select count(*)
      into v_migrated_count
      from private.user_tmdb_credentials c
      join public.profiles p on p.id = c.user_id
     where p.tmdb_session_id is not null
       and char_length(trim(p.tmdb_session_id)) > 0
       and c.tmdb_session_id = trim(p.tmdb_session_id);

    if v_migrated_count < v_source_count then
      raise exception 'TMDB credential migration verification failed (expected %, migrated %)', v_source_count, v_migrated_count;
    end if;

    alter table public.profiles drop column tmdb_session_id;
  end if;
end
$$;

-- 4. Tighten public.profiles grants (keep public SELECT for non-sensitive profile columns)
revoke all on table public.profiles from anon;
grant select on table public.profiles to anon;
grant select, insert, update, delete on table public.profiles to authenticated;
grant all on table public.profiles to service_role;

-- 5. Service-role-only SECURITY DEFINER RPC bridge for server actions
create or replace function public.get_tmdb_session_for_user(p_user_id uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_session_id text;
begin
  if p_user_id is null then
    return null;
  end if;

  select c.tmdb_session_id
    into v_session_id
    from private.user_tmdb_credentials c
   where c.user_id = p_user_id;

  return v_session_id;
end;
$$;

create or replace function public.upsert_tmdb_session_for_user(p_user_id uuid, p_tmdb_session_id text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_trimmed text;
begin
  if p_user_id is null then
    raise exception 'User ID is required';
  end if;

  v_trimmed := nullif(trim(coalesce(p_tmdb_session_id, '')), '');
  if v_trimmed is null then
    raise exception 'TMDB session ID cannot be empty';
  end if;

  insert into private.user_tmdb_credentials (user_id, tmdb_session_id, created_at, updated_at)
  values (p_user_id, v_trimmed, now(), now())
  on conflict (user_id) do update
    set tmdb_session_id = excluded.tmdb_session_id,
        updated_at = now();
end;
$$;

create or replace function public.delete_tmdb_session_for_user(p_user_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if p_user_id is null then
    return;
  end if;

  delete from private.user_tmdb_credentials
   where user_id = p_user_id;
end;
$$;

revoke all on function public.get_tmdb_session_for_user(uuid) from public, anon, authenticated;
grant execute on function public.get_tmdb_session_for_user(uuid) to service_role;

revoke all on function public.upsert_tmdb_session_for_user(uuid, text) from public, anon, authenticated;
grant execute on function public.upsert_tmdb_session_for_user(uuid, text) to service_role;

revoke all on function public.delete_tmdb_session_for_user(uuid) from public, anon, authenticated;
grant execute on function public.delete_tmdb_session_for_user(uuid) to service_role;

notify pgrst, 'reload schema';
