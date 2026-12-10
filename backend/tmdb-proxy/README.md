# Globe IPTV — TMDB Proxy & Edge Cache (Cloudflare Worker)

This Cloudflare Worker keeps your `TMDB_API_KEY` secret on the server and caches TMDB responses at Cloudflare's edge (12h for discover/trending, 24h for details/search), so thousands of app installs share a single TMDB call.

## Deploy in 3 Steps

1. **Login to Cloudflare:**
   ```bash
   cd backend/tmdb-proxy
   npx wrangler login
   ```

2. **Store your TMDB API key securely as a Worker Secret (never commit it to git):**
   ```bash
   npx wrangler secret put TMDB_API_KEY
   ```

3. **Deploy the Worker:**
   ```bash
   npx wrangler deploy
   ```

4. **Connect the Android App:**
   Copy the deployed URL (e.g. `https://globe-iptv-tmdb-proxy.<your-subdomain>.workers.dev`) and add it to `local.properties`:
   ```properties
   tmdb.proxy.url=https://globe-iptv-tmdb-proxy.<your-subdomain>.workers.dev
   ```
   (For local development before deploying the Worker, `tmdb.api.key=...` in gitignored `local.properties` is also supported as a dev fallback.)

## Verify
Open `https://globe-iptv-tmdb-proxy.<your-subdomain>.workers.dev/health` — it should return `{"ok":true,"service":"globe-iptv-tmdb-proxy","configured":true}`.
