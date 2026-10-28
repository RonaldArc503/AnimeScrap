# Episode push

Android publishes an authenticated device snapshot to the `animerx-episode-push` Edge Function
in the existing AnimeRX Supabase project (`xqschticrucpmzlydrbt`). The backend uses the existing
Firebase Admin credential in Vault; no Admin credential or Supabase privileged key is in the APK.

Registration validates the Firebase ID token (including revocation), account moderation, URL
allowlist, maximum 150 followed anime, and a maximum 100 KB body. Device tokens, baselines,
and runtime state live below `adminRuntime/episodePush`, already inaccessible to clients under
the deployed Firestore rules. No existing rules or registration function are replaced.

The five-minute cron authenticates with a separate Vault secret. One transactional lease
prevents overlapping polls. Home feeds are fetched once per source, shared by all devices;
eight rotating detail checks recover entries that have left the feeds. Only published episode
links or AnimeAV1's published episode array are evidence; an announced season total is not.
Only exact HTTPS `jkanime.net/<slug>/` and `animeav1.com/media/<slug>` paths are fetched.
Redirects and source challenges are rejected, with exponential cooldown up to six hours.

Each device starts at its last known/seen episode. Successful FCM acceptance advances that
device's watermark; failures remain retryable. At most ten events fit in one high-priority
data message, without collapse keys that could discard another batch. Android checks the
current account and notification settings before posting and shares persistent deduplication
with local detection. A notification that could not be posted stays locally pending.

## Deploy

1. `deno test policy_test.ts` and `deno check index.ts` (pinned dependencies in `deno.lock`).
2. Apply the infrastructure section of `cron.sql` to AnimeRX, preserving the existing Vault credential.
3. Deploy `index.ts`, `policy.ts`, `deno.json`, and `deno.lock` as `animerx-episode-push`.
   Set `verify_jwt=false`: registration verifies **Firebase** tokens in the handler; cron verifies
   its private Vault key. A Supabase user JWT is not used by this Android app.
   On redeployment explicitly set `import_map_path=deno.json`.
4. Verify unauthenticated registration returns 401 and unauthenticated polling returns 403.
   Invoke one poll through `net.http_post` using the Vault key; inspect `net._http_response`.
5. Install the debug APK without clearing data, open the logged-in app once with episode alerts
   enabled, and confirm `EpisodePush: Push registration updated` and a private device snapshot.
6. Test FCM delivery and notification opening with the app process absent. Then execute the named
   `cron.schedule` statement at the end of `cron.sql` and verify scheduled runs.

## Operations and limits

Runtime status and source cooldowns: `adminRuntime/episodePush` (Admin SDK only).
Cron: `select jobname,schedule,active from cron.job where jobname='animerx-episode-push'`.
Pause: `select cron.unschedule('animerx-episode-push')`; this does not affect registration/login.

Each run handles up to 250 devices, rotating pages if necessary. Device registrations expire
for polling after 90 days; active apps refresh registration at least every 12 hours when a
registration check runs. Follow/unfollow, preference changes, account changes, tracker
completion, and app backgrounding schedule a debounced registration update.

This removes the dependency on the phone running a periodic scraper, but cannot guarantee
instant delivery. Source availability, the five-minute polling interval, large subscription
sets, network/FCM delivery, battery restrictions and OS force-stop still affect timing.
FCM acceptance is not proof of device delivery. The app must be opened and authenticated at
least once after installing this version; force-stopping it in Android Settings requires
opening it again. This is separate from simply removing its recent task.

Public release of the APK is separate from backend deployment and debug device validation.
