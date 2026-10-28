-- Run on AnimeRX (xqschticrucpmzlydrbt). Credential values never leave Vault.
create extension if not exists pg_net with schema extensions;
create extension if not exists pg_cron;
do $$ begin
  if not exists (select 1 from vault.secrets where name = 'animerx_episode_cron_v1') then
    perform vault.create_secret(gen_random_uuid()::text || gen_random_uuid()::text,
      'animerx_episode_cron_v1', 'Private authentication for AnimeRX episode polling');
  end if;
end $$;
create or replace function public.animerx_read_episode_cron_key()
returns text language sql security definer set search_path = '' as $$
  select decrypted_secret from vault.decrypted_secrets where name = 'animerx_episode_cron_v1' limit 1;
$$;
revoke all on function public.animerx_read_episode_cron_key() from public, anon, authenticated;
grant execute on function public.animerx_read_episode_cron_key() to service_role;

-- Register only after deploying and verifying the function. Rerunning updates this named job.
select cron.schedule('animerx-episode-push', '*/5 * * * *', $$
  select net.http_post(
    url := 'https://xqschticrucpmzlydrbt.supabase.co/functions/v1/animerx-episode-push?action=poll',
    headers := jsonb_build_object('Content-Type', 'application/json', 'x-episode-key',
      (select decrypted_secret from vault.decrypted_secrets where name = 'animerx_episode_cron_v1')),
    body := '{}'::jsonb, timeout_milliseconds := 130000
  );
$$);
