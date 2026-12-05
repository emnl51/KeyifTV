create schema if not exists private;

revoke all on schema private from public, anon, authenticated;
grant usage on schema private to service_role;

create table private.user_tmdb_credentials (
  user_id uuid not null primary key references auth.users(id) on delete cascade,
  tmdb_session_id text not null check (char_length(trim(tmdb_session_id)) > 0),
  created_at timestamp with time zone not null default now(),
  updated_at timestamp with time zone not null default now()
);

create trigger set_user_tmdb_credentials_updated_at
before update on private.user_tmdb_credentials
for each row
execute function public.set_updated_at();

alter table private.user_tmdb_credentials enable row level security;

revoke all on table private.user_tmdb_credentials from public, anon, authenticated;
grant select, insert, update, delete on table private.user_tmdb_credentials to service_role;

create policy "Users can view their own tmdb credentials"
on private.user_tmdb_credentials
for select
to authenticated
using ((( select auth.uid() as uid) = user_id));

create policy "Users can insert their own tmdb credentials"
on private.user_tmdb_credentials
for insert
to authenticated
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can update their own tmdb credentials"
on private.user_tmdb_credentials
for update
to authenticated
using ((( select auth.uid() as uid) = user_id))
with check ((( select auth.uid() as uid) = user_id));

create policy "Users can delete their own tmdb credentials"
on private.user_tmdb_credentials
for delete
to authenticated
using ((( select auth.uid() as uid) = user_id));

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
