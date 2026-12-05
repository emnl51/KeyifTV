grant usage on schema public to anon, authenticated, service_role;
revoke all on table public.profiles, public.watchlist, public.histories, public.ratings, public.comments, public.favorite_people, public.recommendation_feedback, public.user_preferences from public, anon;
grant select (id, username) on table public.profiles to anon;
grant select on table public.comments to anon;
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
