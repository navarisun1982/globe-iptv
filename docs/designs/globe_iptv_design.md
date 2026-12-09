# Globe IPTV — Android Mobile & Android TV M3U/M3U8 Application

*   **Author:** Gamal Farag
*   **Status:** Proposed
*   **Date:** 2026-12-09

--------------------------------------------------------------------------------

## Overview

Globe IPTV is a free, personal-use (sideloaded) native Android application built in Kotlin for both Android Mobile (`:app-mobile` with Jetpack Compose `material3`) and Android TV (`:app-tv` with Compose for TV `tv.material3`) targeting Android 8.0 (API 26) and newer. Both shells share core business logic, streaming playlist ingestion, SQLite storage, Media3 ExoPlayer playback, free metadata enrichment, and JSON-driven source scraping under one dark visual identity (`Globe — Cinematic Streaming` / `Dark Cinema Minimalism`, Stitch mobile project `14221362671920030543` and TV project `10218187616205325780`) with full Arabic (RTL) and English (LTR) support.

## The Problem

Personal IPTV users managing large Bring-Your-Own-Playlist (BYOP) M3U and M3U8 subscriptions face five recurring failures on existing Android TV and mobile clients:

1. **Crashes and freezes on large playlists on low-end Android TV boxes:** Commercial M3U/M3U8 subscriptions routinely bundle 200,000 to 1,000,000 combined live channels, movies, and series episodes. Standard Android 8 TV boxes often have 1–2 GB of RAM and 8 GB of eMMC storage. Loading playlists into memory, duplicating titles in search indexes, or leaving image/video buffers uncapped triggers `OutOfMemoryError`, `SQLiteFullException`, or multi-minute UI freezes.
2. **Painful TV subscription onboarding:** Typing 120-character M3U URLs with tokens on a TV D-Pad remote is error-prone and slow, and existing companion apps often fail on real home Wi-Fi networks or force users to install extra mobile software just to paste a link.
3. **Sparse metadata in raw M3U/M3U8 files:** Plain M3U files carry only stream URLs, titles, group labels, and logo URLs—leaving movie and series detail views empty of synopses, ratings, seasons, and cast. Conversely, bulk-fetching metadata for hundreds of thousands of entries hits API rate limits and takes days.
4. **Leaking adult categories:** Many IPTV clients only hide adult tabs behind a UI PIN screen while still surfacing adult entries in global search, recently watched lists, or home rows.
5. **Fragile external streaming sources:** Hardcoding website scrapers inside an Android app forces full APK rebuilds whenever a site changes its domain or HTML layout.

Globe IPTV solves these problems by combining a streaming, disk-backed 1,000,000-entry M3U/M3U8 engine (built for Android 8 hardware limits), zero-typing local-HTTP QR phone-to-TV onboarding, fail-closed database-level Adult PIN isolation, a lazy free metadata provider chain (TVmaze, Wikidata, and free non-commercial TMDB/Trakt), and a declarative JSON-configured scraper layer that consumes normalized metadata without requiring APK recompilation.

## Goals

*   **G1 — 1M-Entry Android 8 TV Survival:** Import, index, paginate, and search up to 1,000,000 combined M3U/M3U8 entries (Live TV, Movies, Series episodes) on a 1–2 GB RAM / 8 GB flash Android 8.0 (API 26) TV box without `OutOfMemoryError`, `SQLiteFullException`, or ANRs, keeping active runtime memory under ~150 MB during browsing.
*   **G2 — Zero-Typing Phone-to-TV Subscription Management:** Add, switch, refresh, hide/pin groups, and remove multiple M3U/M3U8 subscriptions on both Mobile and TV, including scanning a TV QR code with any phone camera (via an ephemeral TV-hosted web form) or Globe Mobile to push URLs or upload local `.m3u` files in under 30 seconds.
*   **G3 — Unified Single-Theme Mobile & TV Experience with RTL/LTR:** Deliver one dark visual identity (`#0A0A0F` canvas, `#121218`/`#16161F`/`#1F1F2B` surface tiers, `#00E5FF` electric cyan accent) across `:app-mobile` (touch, bottom nav) and `:app-tv` (10-foot D-Pad navigation rail, `#00E5FF` focus rings, overscan safe margins), with full Arabic RTL (`Tajawal`) and English LTR (`Red Hat Display` + `Inter`) support.
*   **G4 — Lazy Free Metadata & JSON-Configured Scraper Resolution:** Enrich visible and opened Movies/Series lazily from free metadata sources (TVmaze, Wikidata, and optional free TMDB/Trakt) with series-level caching, and pass normalized metadata (`title`, `year`, IDs, `season`, `episode`) into user-editable JSON scraper provider configs to resolve additional stream candidates without recompiling the app.
*   **G5 — Fail-Closed Adult PIN Isolation:** Enforce PIN-locked Adult category hiding at the SQLite/FTS5 query layer so locked adult entries never appear in Home rows, global Search, Watch History, or Favorites, and auto-lock when backgrounded.
*   **G6 — Dependable Hardware/Software Playback on Android 8:** Play HLS, MPEG-TS, and VOD streams via a single-instance Media3 ExoPlayer with capped buffers, header-based container sniffing, custom HTTP headers (`User-Agent`/`Referer`), software audio decoding fallback (AC-3/E-AC-3/DTS), track/subtitle selection, and quick TV D-Pad channel zapping.

## Non-Goals

*   **NG1 — Multiple Themes:** No light mode, theme switcher, or custom skin engine in v1.
*   **NG2 — XMLTV EPG Program Grid:** Deferred from v1; Live TV relies on Favorites, Recents, Group Browser, and quick channel zapping.
*   **NG3 — Xtream Codes API & Stalker/MAC Portals:** v1 supports M3U and M3U8 playlists (and user-supplied JSON scraper configs) only.
*   **NG4 — Advanced Companion/Media Features:** No PVR/stream recording, multi-view split screen, Chromecast, cloud account sync across devices, or iOS client.
*   **NG5 — Google Play Store Distribution:** Personal-use sideloaded APK/AAB distribution only.
*   **NG6 — Hardcoded Kotlin Site Scrapers or Anti-Bot Bypass:** No hardcoded per-site Kotlin scraper logic and no automated CAPTCHA/Cloudflare Turnstile bypasses; JSON providers fail cleanly and surface block status when gated.

## Open Questions

*   **OQ1 — JSON Scraper Schema Security & Distribution:** Should users load/update `providers.json` exclusively via local file import / QR web portal, or also via a user-configured remote JSON URL with periodic refresh?
*   **OQ2 — Optional TMDB/Trakt Keys:** Should free non-commercial TMDB/Trakt API keys be entered by the user in Settings (keeping the APK binary keyless) or bundled via local `local.properties` build config for personal builds?

## Critical User Journeys (CUJs)

### CUJ 1: Zero-Typing QR Onboarding & 1,000,000-Entry Import on Android TV

*   **Given**: A user installs `:app-tv` on a standard Android 8.0 TV box (1–2 GB RAM, 8 GB storage) on the same Wi-Fi network as their phone, with zero playlists configured.
*   **When**: The user opens the Playlists screen on TV, scans the displayed QR code with their phone camera (or Globe Mobile), pastes a 250 MB M3U8 subscription URL (or uploads a local `.m3u` file) containing ~1,000,000 combined Live, Movie, and Series entries, and submits.
*   **Then**: The TV verifies sufficient free storage via `StatFs`, shuts down the ephemeral local HTTP pairing server immediately after receipt, streams and indexes the playlist in chunked SQLite transactions without OOM or UI freezes, collapses series episodes into grouped shows, displays live import progress, and allows instant D-Pad browsing and Arabic/English FTS5 search across the catalog.

### CUJ 2: Lazy Free Metadata Enrichment & JSON Scraper Stream Resolution

*   **Given**: The user has an imported M3U playlist (or searches a movie/series) where raw entries contain only titles and stream URLs without ratings or synopses, and at least one JSON scraper config is loaded.
*   **When**: The user focuses or opens a Movie or Series detail screen and selects "Sources" or "Play".
*   **Then**: The app checks its local metadata cache first; on a cache miss, it queries the free metadata provider chain (TVmaze for series/episodes, Wikidata/Wikipedia for movies and Arabic summaries, with optional free TMDB/Trakt) and populates the poster, rating, synopsis, and season list. Passing the normalized metadata (`title`, `year`, IDs, `season`, `episode`) to the JSON scraper engine resolves available stream candidates within strict per-provider timeouts, reporting unreachable or anti-bot-gated providers cleanly while allowing immediate playback of any valid M3U or resolved stream.

### CUJ 3: Fail-Closed Adult Section PIN Lock Across All Surfaces

*   **Given**: An imported M3U playlist contains adult categories flagged by group heuristics or marked as Adult by the user, and the user has set a 4-digit PIN.
*   **When**: The Adult Section is locked and the user browses Home, switches categories, runs global Arabic/English Search, or checks Recently Watched.
*   **Then**: Zero adult channels, movies, or thumbnails appear in any screen, search result, or persistent thumbnail cache. When the user navigates to the Adult Section, enters the correct 4-digit PIN on the TV D-Pad keypad or mobile keypad, adult categories become queryable for the active session and automatically re-lock when the app moves to the background (`ON_STOP`) or times out.

### CUJ 4: Live TV Playback & Quick D-Pad Channel Zapping (RTL & LTR)

*   **Given**: The user has at least one active M3U/M3U8 playlist with Live TV channels and sets the device or app language to Arabic (RTL) or English (LTR).
*   **When**: The user selects a live channel on Android TV, presses D-Pad Left/Up/Down (`CH+`/`CH-`) to open the translucent Quick Channel Drawer or zap channels, and switches audio or subtitle tracks.
*   **Then**: The single-instance Media3 ExoPlayer releases the previous stream cleanly, sniffs the container format (HLS/MPEG-TS), decodes audio (including AC-3/E-AC-3/DTS via software FFmpeg fallback if hardware decoding is absent), mirrors all chrome and channel drawers to RTL in Arabic (`Tajawal`) while keeping seekbars and `-10s/+10s` transport controls in LTR temporal direction, and preserves Favorites and Watch History across future playlist refreshes.

--------------------------------------------------------------------------------

## Technical Plan (Architecture)

### 1. Multi-Module Project Topology

To avoid mixing incompatible Jetpack Compose toolkits (`androidx.compose.material3` vs `androidx.tv.material3`) and to keep the TV APK small on 8 GB Android TV boxes (excluding CameraX/ML Kit from TV builds), the repository splits into two thin app shells over shared `:core:*` and `:feature:*` modules:

```text
+-------------------------------+       +--------------------------------------+
|          :app-mobile          |       |               :app-tv                |
|  - Compose material3 (Touch)  |       |  - Compose tv.material3 (10-ft D-Pad)|
|  - Bottom Nav + PiP           |       |  - Left Nav Rail + Overscan + Focus  |
|  - CameraX / ML Kit QR Scan   |       |  - QR Generator + LAN HTTP Portal    |
+---------------+---------------+       +-------------------+------------------+
                |                                           |
                +---------------------+---------------------+
                                      v
+------------------------------------------------------------------------------+
|                   Shared :feature:* StateHolders / ViewModels                |
|  home | live | movies | series | detail | search | player | playlists | pin  |
+-------------------------------------+----------------------------------------+
                                      v
+------------+------------+-----------+------------+------------+--------------+
| :core:     | :core:     | :core:    | :core:     | :core:     | :core:       |
| parser     | database   | metadata  | scraper    | player     | designsystem |
| (Okio M3U) | (Room+FTS5)| (TVmaze/  | (JSON      | (Media3 +  | (Globe dark  |
|            |            |  Wikidata |  provider  |  FFmpeg    |  tokens +    |
|            |            |  +TMDB)   |  engine)   |  audio)    |  Tajawal)    |
+------------+------------+-----------+------------+------------+--------------+
|            :core:pairing (Ktor CIO LAN)  |  :core:security (PBKDF2 PIN)      |
|                       :core:model (Pure Kotlin Domain)                       |
+------------------------------------------------------------------------------+
```

### 2. Core Data Flow Pipelines

#### Pipeline A: Zero-Typing QR Onboarding & 1,000,000-Entry Streaming Ingestion

```text
[Phone Camera / Globe Mobile]
       |  HTTP POST (URL, .m3u file, or providers.json + 1-time token)
       v
[TV Ephemeral Ktor CIO Server (0.0.0.0:<port>, 5-min TTL)]
       |  Shut down server on receipt
       v
[StatFs Free-Space Pre-Check (>= 2.5x estimated DB delta, min 500 MB free)]
       |
       v
[Okio BufferedSource Streaming Parser]
  |-- Rejects single-stream HLS manifests (#EXT-X-TARGETDURATION / #EXT-X-STREAM-INF)
  |-- Sniffs BOM / UTF-8 vs Windows-1256 (Arabic) & optional gzip
  |-- Normalizes Arabic/Latin search text & classifies Live / Movie / Series / Adult
  |-- Extracts Series key + season/episode (S01E02, Arabic season/episode patterns)
       |  Chunks of 3,000 rows
       v
[Room + BundledSQLiteDriver (WAL mode, new sync_generation)]
  |-- Bulk insert into `media_entries` + upsert `series_summary`
  |-- Update external-content FTS5 index (`media_entries_fts`)
  |-- Atomic swap: delete old `sync_generation` rows for this `playlist_id`
       |
       v
[Paging 3 (pageSize=60, maxSize=240, placeholders=false) -> Compose UI]
```

#### Pipeline B: Lazy Free Metadata Chain to JSON Scraper Stream Resolution

```text
[User Focuses / Opens Movie or Series Detail]
       |
       v
[MetadataRepository (Single-Flight Deduplication by normalized_title + year + type)]
  1. Check local Room `metadata_cache` (hit -> return immediately)
  2. Series -> TVmaze API (free, keyless, >=20 req/10s per IP)
  3. Movies / Arabic Synopsis -> Wikidata + Wikipedia REST API (free, keyless, CC0)
  4. Optional Secondary -> Free non-commercial TMDB / Trakt + Fanart.tv (if key set)
  5. Save normalized MetadataRecord (title, year, imdbId, tmdbId, tvmazeId, poster, rating)
       |
       v (When user taps "Sources" or "Play")
[JsonScraperEngine (Bounded Concurrent Pool, 6s per-provider timeout)]
  |-- Loads enabled `scraper_providers` (user-editable declarative JSON configs)
  |-- Renders search URL templates with normalized metadata fields
  |-- Executes OkHttp GET/POST + Jsoup CSS / JSONPath extraction
  |-- Maps HTTP 403/429/CAPTCHA responses to `ProviderResult.Blocked` (no bypass)
       |
       v
[Merged StreamCandidate List (M3U Direct URL + Resolved Scraper Streams)]
       |
       v
[Single-Instance Media3 ExoPlayer (Header Sniffing + FFmpeg Audio Fallback)]
```

### 3. Storage & SQLite Schema Design (Android 8 API 26 Safe)

Because Android 8.0 ships system SQLite `3.18.2` without FTS5 compiled in, `:core:database` uses Room 2.7+ configured with `androidx.sqlite:sqlite-bundled` (`BundledSQLiteDriver`). To keep flash usage minimal on 8 GB TV boxes, the FTS5 virtual table uses **external content** (`content='media_entries'`, `content_rowid='id'`) so 1,000,000 titles are never duplicated on disk.

| Table | Primary Key / Indexes | Purpose |
| :--- | :--- | :--- |
| `playlists` | `id` (PK) | Stores subscription name, source URL/path, `enabled`, `active_generation`, `entry_count`, `last_synced_at`, custom HTTP headers. |
| `media_entries` | `id` (PK); Indexes: `(playlist_id, sync_generation)`, `(content_type, is_adult, group_name)`, `(series_key, season, episode)`, `content_key` | Holds every Live, Movie, and Series Episode row: `title`, `search_title` (Arabic/Latin normalized), `group_name`, `stream_url`, `logo_url`, `content_type`, `is_adult`, `series_key`, `season`, `episode`, `year`, `http_user_agent`, `http_referrer`, `sync_generation`. |
| `media_entries_fts` | Virtual FTS5 (`content='media_entries'`, `tokenize='unicode61 remove_diacritics 2'`) | Full-text search over `search_title` and `group_name` with `bm25()` ranking; every search query joins `media_entries` with `WHERE is_adult = 0 OR :isAdultUnlocked = 1`. |
| `series_summary` | `(playlist_id, series_key)` (PK); Index: `(is_adult, group_name)` | Pre-aggregated parent show rows created during import so 100 episodes render as 1 poster card and trigger only 1 metadata lookup. |
| `group_preferences` | `(playlist_id, group_name)` (PK) | Stores per-group user overrides: `is_hidden`, `is_pinned`, `forced_content_type`, `is_adult_override`. |
| `user_media_state` | `content_key` (PK, SHA-256 of `stream_url` with fallback `(normalized_title, content_type, season, episode)`) | Persists `is_favorite`, `last_watched_at`, `resume_position_ms`, `duration_ms` across playlist re-imports without depending on volatile SQLite `rowId`s. |
| `metadata_cache` | `cache_key` (PK: `normalized_title\|year\|type`) | Stores fetched poster URL, backdrop URL, synopsis (AR/EN), rating, external IDs (`tvmaze_id`, `wikidata_id`, `imdb_id`, `tmdb_id`), source attribution, and `fetched_at` TTL. |
| `scraper_providers` | `id` (PK) | Stores enabled state, priority, and declarative JSON config payload for each user-configured scraping source. |

### 4. Declarative JSON Scraper Schema (`providers.json`)

Each provider entry in `providers.json` defines declarative HTTP + extraction rules without executing arbitrary code:

```json
{
  "id": "example_source",
  "name": "Example Source",
  "enabled": true,
  "supports": ["movie", "series"],
  "baseUrl": "https://example.invalid",
  "headers": { "User-Agent": "Mozilla/5.0 ..." },
  "search": {
    "urlTemplate": "{baseUrl}/search?q={titleEncoded}&y={year}",
    "method": "GET",
    "resultSelector": ".movie-card a",
    "titleAttr": "title",
    "hrefAttr": "href"
  },
  "extract": {
    "mode": "css_or_jsonpath",
    "streamSelector": "video source",
    "streamAttr": "src",
    "regexFallback": "https?://[^\"']+\\.m3u8[^\"']*"
  }
}
```

*   **Metadata Handoff:** Before executing `search.urlTemplate`, the engine populates `{title}`, `{titleEncoded}`, `{year}`, `{imdbId}`, `{tmdbId}`, `{tvmazeId}`, `{season}`, `{episode}`, `{seasonPadded}`, and `{episodePadded}` from `MetadataRecord`.
*   **Failure Isolation:** Providers run in parallel with a 6-second timeout per provider and a bounded dispatcher (max 4 concurrent providers). Malformed selectors, timeouts, HTTP errors, or anti-bot pages return structured `ProviderResult.Error` / `ProviderResult.Blocked` states without affecting M3U playback or other providers.

### 5. Single-Instance Media3 Playback & Localization Rules

*   **Single Hardware Decoder Guard:** `:core:player` owns a single `ExoPlayer` instance across the app lifecycle. Hero banners never auto-play video previews. Switching channels calls `stop()` and `clearMediaItems()` before setting the next `MediaItem` to prevent `MediaCodec` resource leaks on Android 8 Amlogic/Rockchip SoCs.
*   **Memory & Codec Configuration:** `DefaultLoadControl` caps `targetBufferBytes` at 12 MB (`minBufferMs = 10_000`, `maxBufferMs = 25_000`). The Media3 FFmpeg audio extension decodes AC-3, E-AC-3, DTS, and MPEG-L2 in software when hardware decoders are absent. `DefaultExtractorsFactory` and header/MIME sniffing handle extensionless IPTV stream URLs (`http://host/live/12345`).
*   **Design Tokens & RTL/LTR:** `:core:designsystem` enforces the `Globe` YAML/JSON tokens (`#0A0A0F`, `#121218`, `#16161F`, `#1F1F2B`, `#00E5FF`, `#F3EFF7`, `#ACAAB1`) and bundles `Red Hat Display`, `Inter`, and full-weight `Tajawal`. In Arabic (`dir="rtl"`), navigation rails, drawers, and lists mirror right-to-left, while video seekbars and `-10s / +10s` transport controls stay locked to `LayoutDirection.Ltr` (standard temporal media direction).

--------------------------------------------------------------------------------

## Non-Functional Requirements

*   **Performance & Memory Budget (Android 8, 1 GB RAM / 8 GB Flash):**
    *   Active heap usage stays under **150 MB** during 1,000,000-row browsing and search.
    *   Coil 3 image loader is capped at **10% of available app RAM** and **64 MB disk cache**, with explicit `Modifier.size()` downsampling on all poster/logo requests.
    *   M3U streaming import processes in **3,000-row transactions** with zero full-file string buffering; `StatFs` blocks import with a clear disk-space warning if free storage is below the safe threshold.
    *   Android App Bundle (AAB) ABI splits separate `armeabi-v7a` and `arm64-v8a` builds so `sqlite-bundled` and Media3 FFmpeg `.so` binaries only ship for the device's architecture.
*   **Security & Privacy:**
    *   **Fail-Closed Adult Quarantine:** Every DAO query and FTS5 join enforces `WHERE is_adult = 0 OR :isAdultUnlocked = 1`. Adult unlock state lives in memory only, resets on `ProcessLifecycleOwner` `ON_STOP` and after 15 minutes of inactivity, and disables persistent Coil disk caching for adult images while locked.
    *   **PIN Storage:** User 4-digit PIN is hashed with salted `PBKDF2WithHmacSHA256` (100,000 iterations) and stored in Android Keystore-backed `EncryptedSharedPreferences`.
    *   **QR Pairing Security:** Ephemeral Ktor LAN server opens only while the QR Pairing screen is visible, binds a cryptographically random single-use token valid for 5 minutes, caps upload size, and shuts down immediately after one submission or screen exit.
    *   **Cleartext Network Policy:** `network_security_config.xml` permits cleartext `http://` for BYOP IPTV stream playback and local LAN QR pairing while enforcing HTTPS for metadata APIs (TVmaze, Wikidata, TMDB, Trakt).
*   **Reliability & State Preservation:**
    *   Playlist refresh uses generation-tag swaps so failed mid-download imports roll back cleanly without wiping the user's previous catalog.
    *   Favorites and resume timestamps survive playlist refreshes via stable `content_key` hashing.

--------------------------------------------------------------------------------

## Alternatives Considered

### Alternative A: Single Universal APK (Mobile and TV in One Module)

*   **Pros**: One build artifact to distribute and install; simpler initial Gradle setup.
*   **Cons**: Forces mobile-only dependencies (`androidx.compose.material3`, CameraX, ML Kit barcode scanning) onto 8 GB Android TV boxes, risking storage exhaustion; increases the risk of accidentally mixing incompatible `material3` and `tv.material3` composables in the same tree.
*   **Reason for Rejection**: Rejected by author: splitting `:app-mobile` and `:app-tv` over shared `:core:*` and `:feature:*` modules keeps the TV APK small and prevents toolkit conflicts while preserving ~75% code reuse.

### Alternative B: System SQLite with FTS4 on Android 8 (API 26)

*   **Pros**: Zero added native binary size (avoids ~2.5–3.5 MB per ABI for `sqlite-bundled`).
*   **Cons**: Android 8.0 ships SQLite `3.18.2` without FTS5, and vendor TV box ROMs exhibit inconsistent SQLite builds and tokenizer bugs; FTS4 lacks `bm25()` relevance ranking and `trigram` substring search needed for noisy 1,000,000-entry IPTV titles.
*   **Reason for Rejection**: Rejected: `androidx.sqlite:sqlite-bundled` (`BundledSQLiteDriver`) with external-content FTS5 and AAB ABI splits gives predictable, crash-free 1M-row Arabic/Latin search across all Android 8+ devices at minimal per-ABI cost.

### Alternative C: Eager Background TMDB-Only Enrichment During Import

*   **Pros**: Allows immediate global sorting and filtering by external ratings across the entire catalog once finished.
*   **Cons**: Querying 300,000+ VOD entries against TMDB (~40 requests / 10 seconds) takes over 21 hours of continuous requests, triggers HTTP 429 bans, saturates eMMC write endurance on budget TV boxes, and ties the app to a single API key.
*   **Reason for Rejection**: Rejected by author: a lazy viewport/detail provider chain led by keyless free sources (TVmaze + Wikidata/Wikipedia, with optional free non-commercial TMDB/Trakt) and series-level caching avoids rate-limit stalls and keeps imports fast.

### Alternative D: Companion-App-Only Phone-to-TV Pairing (mDNS/NSD)

*   **Pros**: Enables native Bluetooth/mDNS discovery between Globe Mobile and Globe TV without opening a browser.
*   **Cons**: Fails when users have not installed Globe Mobile first; mDNS (`.local`) frequently drops across mesh routers and 2.4/5 GHz band splits.
*   **Reason for Rejection**: Rejected: an ephemeral TV-hosted HTTP portal (`http://<lan-ip>:<port>/pair?t=<token>`) works with any phone camera out of the box, still supports native 1-tap sharing from Globe Mobile, and pairs with a USB/local-file fallback when router AP isolation blocks LAN traffic.

### Alternative E: Hardcoded Kotlin Website Scrapers

*   **Pros**: Slightly easier to write complex per-site parsing logic directly in Kotlin code with compile-time checks.
*   **Cons**: Streaming websites change domains, URL structures, and HTML layouts frequently; hardcoding scrapers forces rebuilding and reinstalling APKs on both phone and TV for every site change.
*   **Reason for Rejection**: Rejected by author: declarative `providers.json` configs fed by normalized metadata from the free metadata chain allow updating domains and selectors at runtime without recompiling the app.

### Alternative F: Multiple Selectable Visual Themes

*   **Pros**: Lets users switch between light/dark palettes or alternative IPTV layout skins.
*   **Cons**: Multiplies UI verification across touch and 10-foot D-Pad focus rings, overscan margins, and RTL/LTR mirroring.
*   **Reason for Rejection**: Rejected by author: v1 standardizes on one dark visual system (`Globe — Cinematic Streaming` / `Dark Cinema Minimalism`).

--------------------------------------------------------------------------------

### Additional Resources

*   Predecessor RFC: [docs/designs/globe_iptv.md](./globe_iptv.md)
*   Stitch Mobile Design Project (`Globe Streaming Mobile App`): `https://stitch.google.com/projects/14221362671920030543`
*   Stitch Android TV Design Project (`Globe IPTV — Android TV`): `https://stitch.google.com/projects/10218187616205325780`

### Future Improvements

*   **XMLTV EPG Program Guide**: Add streaming XMLTV ingestion (`xmltv_programs` table with time-window pruning) and a 10-foot TV timeline EPG grid in v2.
*   **Xtream Codes API Support**: Add optional Xtream Codes authentication alongside M3U/M3U8 for providers that expose structured VOD/Series APIs natively.
*   **Encrypted Local Backup / Export**: Allow exporting playlists, favorites, group overrides, and `providers.json` to a single portable backup file via the QR web portal or USB.

--------------------------------------------------------------------------------

## Detailed Implementation Plan

### Target Files to Create/Modify

#### 1. `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties` (Create)

*   **Type / Scope**: Root Gradle Build & Dependency Version Catalog
*   **Proposed Changes**: Define multi-module workspace (`:app-mobile`, `:app-tv`, `:core:model`, `:core:designsystem`, `:core:database`, `:core:parser`, `:core:metadata`, `:core:scraper`, `:core:player`, `:core:pairing`, `:core:security`, `:feature:catalog`, `:feature:player`, `:feature:playlists`, `:feature:settings`). Pin Kotlin 2.1+, AGP 8.7+, `minSdk = 26`, `targetSdk = 35`, Compose BOM, `androidx.tv:tv-material`, Room 2.7+ with `androidx.sqlite:sqlite-bundled`, Paging 3, Media3 (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-ui`, FFmpeg audio extension), OkHttp/Okio, Ktor Server CIO, Jsoup, Coil 3, Hilt/KSP, CameraX/ML Kit (mobile only), ZXing Core (TV QR generation), and JUnit5/Turbine/Robolectric. Configure AAB ABI splits (`armeabi-v7a`, `arm64-v8a`) and R8/ProGuard rules.

#### 2. `core/model/src/main/kotlin/com/globeiptv/core/model/DomainModels.kt` (Create)

*   **Type / Scope**: Core Domain Models (Pure Kotlin)
*   **Proposed Changes**: Define immutable data classes and enums: `ContentType` (`LIVE`, `MOVIE`, `SERIES_EPISODE`), `Playlist`, `MediaItem`, `SeriesGroup`, `GroupPreference`, `UserMediaState`, `MetadataRecord` (with `tvmazeId`, `wikidataId`, `imdbId`, `tmdbId`, `posterUrl`, `backdropUrl`, `rating`, `synopsisAr`, `synopsisEn`, `attribution`), `ScraperProviderConfig`, `StreamCandidate`, `ProviderResult` (`Success`, `Empty`, `Blocked`, `Error`), and `ImportProgress`.

#### 3. `core/designsystem/src/main/kotlin/com/globeiptv/core/designsystem/GlobeTheme.kt`, `GlobeTypography.kt`, `RtlHelpers.kt` & `res/font/*.ttf` (Create)

*   **Type / Scope**: Shared Design System & Bundled Typography
*   **Proposed Changes**: Encode canonical `Globe — Cinematic Streaming` / `Dark Cinema Minimalism` tokens (`#0A0A0F` canvas, `#121218` surface-low, `#16161F` surface, `#1F1F2B` surface-high, `#00E5FF` electric cyan primary, `#001F24` on-primary, `#F3EFF7` on-surface, `#ACAAB1` on-surface-variant, `#282834` outline-variant, `#FF5449` error). Bundle `Red Hat Display`, `Inter`, and full-weight `Tajawal` fonts; switch headline/body font family automatically when `Locale` is Arabic (`RTL`). Provide `LtrTemporalBox` helper so video seekbars and `-10s/+10s` controls stay LTR under RTL locales, plus `TvOverscanPadding` (`27.dp` vertical / `48.dp` horizontal) and `GlobeFocusBorder` (`2.dp`, `#00E5FF`).

#### 4. `core/database/src/main/kotlin/com/globeiptv/core/database/GlobeDatabase.kt`, `Entities.kt`, `Daos.kt`, `DatabaseModule.kt` (Create)

*   **Type / Scope**: Room + Bundled SQLite FTS5 Storage Layer
*   **Proposed Changes**:
    *   Configure `Room.databaseBuilder(...).setDriver(BundledSQLiteDriver()).setJournalMode(WAL)` so FTS5 runs identically on Android 8 (API 26) and newer without crashing on missing system FTS5.
    *   Define entities: `PlaylistEntity`, `MediaEntryEntity`, `MediaEntryFtsEntity` (`@Fts5(contentEntity = MediaEntryEntity::class)` external content with `unicode61 remove_diacritics 2`), `SeriesSummaryEntity`, `GroupPreferenceEntity`, `UserMediaStateEntity`, `MetadataCacheEntity`, and `ScraperProviderEntity`.
    *   Define DAOs (`PlaylistDao`, `CatalogDao`, `SeriesDao`, `UserStateDao`, `MetadataCacheDao`, `ScraperProviderDao`) with fail-closed `WHERE (e.is_adult = 0 OR :isAdultUnlocked = 1)` enforced in **every** browse, carousel, and FTS5 `MATCH` query, `PagingSource` factories (`pageSize = 60`, `maxSize = 240`), chunked insert helpers, and atomic `swapPlaylistGeneration(playlistId, newGeneration)` cleanup.

#### 5. `core/parser/src/main/kotlin/com/globeiptv/core/parser/M3uStreamParser.kt`, `TitleNormalizer.kt`, `PlaylistImporter.kt` (Create)

*   **Type / Scope**: Zero-OOM 1,000,000-Entry Streaming M3U/M3U8 Ingestion Engine
*   **Proposed Changes**:
    *   `M3uStreamParser`: Reads line-by-line from Okio `BufferedSource` (auto-gunzip if gzipped, BOM/charset sniffing for `UTF-8` vs `Windows-1256`). Rejects single-channel HLS media manifests (`#EXT-X-TARGETDURATION` / `#EXT-X-STREAM-INF`) with a clear typed error. Parses `#EXTINF`, `tvg-id`, `tvg-name`, `tvg-logo`, `group-title`, `#EXTGRP`, and `#EXTVLCOPT` (`http-user-agent`, `http-referrer`) without holding full files in memory.
    *   `TitleNormalizer`: Strips IPTV noise tags (`|AR|`, `[4K]`, `NF -`), folds Arabic characters (`أ/إ/آ -> ا`, `ى -> ي`, `ة -> ه`, removes tashkeel) into `search_title`, extracts `year`, detects Series season/episode patterns (`S01E02`, `1x02`, `الموسم 1 الحلقة 2`), computes stable `content_key` (SHA-256 of stream URL / normalized fallback), and flags `is_adult` from group-level keywords.
    *   `PlaylistImporter`: Checks free storage via `StatFs` (>= 500 MB minimum / 2.5x estimated delta), streams parsed entries in 3,000-row transactions into Room under a new `sync_generation`, updates `series_summary`, emits `Flow<ImportProgress>`, and atomically removes stale rows on completion (rolling back cleanly on network/disk error).

#### 6. `core/metadata/src/main/kotlin/com/globeiptv/core/metadata/MetadataRepository.kt`, `TvMazeClient.kt`, `WikidataClient.kt`, `OptionalTmdbTraktClient.kt` (Create)

*   **Type / Scope**: Lazy Free Metadata Provider Chain
*   **Proposed Changes**:
    *   `MetadataRepository`: Single-flight in-memory coalescing map + Room `metadata_cache` lookup keyed by `normalized_title|year|content_type` (series-level deduplication so 100 episodes trigger 1 lookup).
    *   `TvMazeClient`: Free, keyless HTTP client (`https://api.tvmaze.com/singlesearch/shows`) with token-bucket throttle (<= 18 req/10s) for Series posters, ratings, synopses, and episode lists.
    *   `WikidataClient`: Free, keyless Wikidata/Wikipedia REST API client (`CC0`) for Movie metadata, external IMDb/TMDB IDs, and Arabic/English summaries.
    *   `OptionalTmdbTraktClient`: Activates only if the user enters a free non-commercial TMDB/Trakt API key in Settings (or local build config), appending mandatory TMDB attribution metadata.

#### 7. `core/scraper/src/main/kotlin/com/globeiptv/core/scraper/JsonScraperEngine.kt`, `ProviderConfigParser.kt`, `ScraperRepository.kt` (Create)

*   **Type / Scope**: Declarative JSON-Configured Metadata-to-Stream Scraper Engine
*   **Proposed Changes**:
    *   `ProviderConfigParser`: Validates and deserializes user-imported `providers.json` definitions (`baseUrl`, `headers`, `search.urlTemplate`, `resultSelector`, `extract.streamSelector`, `regexFallback`) using `kotlinx.serialization`.
    *   `JsonScraperEngine`: Accepts a `MetadataRecord` (plus optional `season`/`episode`), substitutes template variables (`{title}`, `{titleEncoded}`, `{year}`, `{imdbId}`, `{tmdbId}`, `{tvmazeId}`, `{season}`, `{episode}`), dispatches up to 4 enabled providers concurrently with a strict 6-second timeout per provider, extracts candidate stream URLs via Jsoup CSS / JSONPath / regex, and maps HTTP 403/429 or Cloudflare/CAPTCHA HTML markers to `ProviderResult.Blocked` cleanly without bypassing.
    *   `ScraperRepository`: Manages CRUD/enable/disable/import of JSON provider configs in `scraper_providers`.

#### 8. `core/player/src/main/kotlin/com/globeiptv/core/player/GlobePlayerController.kt`, `MediaSourceFactory.kt` (Create)

*   **Type / Scope**: Single-Instance Media3 ExoPlayer & Hardware/Software Decoder Manager
*   **Proposed Changes**: Owns one `ExoPlayer` instance configured with `DefaultLoadControl` (12 MB buffer cap, `10s` min / `25s` max), `DefaultRenderersFactory` with `EXTENSION_RENDERER_MODE_PREFER` for Media3 FFmpeg audio decoding (AC-3/E-AC-3/DTS/MPEG-L2), OkHttp `DataSource.Factory` supporting per-stream `User-Agent`/`Referer` headers and cross-protocol HTTP redirects, and header/MIME container sniffing for extensionless IPTV URLs. Exposes `StateFlow<PlaybackUiState>` (tracks, subtitles, buffering, error, current channel, live vs VOD flag) and clean `stopAndSwitch()` for instant TV zapping without leaking `MediaCodec` decoders.

#### 9. `core/pairing/src/main/kotlin/com/globeiptv/core/pairing/TvPairingServer.kt`, `PairingWebPage.kt`, `MobilePairingClient.kt` (Create)

*   **Type / Scope**: Ephemeral LAN HTTP QR Pairing Server & Mobile Sender
*   **Proposed Changes**:
    *   `TvPairingServer`: Starts an embedded Ktor CIO HTTP server on `0.0.0.0:<ephemeral_port>` only while the TV QR Pairing screen is active; generates a 128-bit single-use token with a 5-minute TTL; serves `PairingWebPage` (minimal RTL/LTR responsive HTML form styled in `#0A0A0F`/`#00E5FF`) accepting M3U URLs, `.m3u` file uploads, or `providers.json` uploads; shuts down immediately after receipt or screen exit.
    *   `MobilePairingClient`: Used by `:app-mobile` when scanning the TV QR code; explicitly binds OkHttp to the active Wi-Fi `Network` via `ConnectivityManager` to prevent cellular-preferred routing failures, and surfaces clear AP-isolation diagnostics if unreachable.

#### 10. `core/security/src/main/kotlin/com/globeiptv/core/security/AdultPinManager.kt` (Create)

*   **Type / Scope**: Salted PBKDF2 PIN & Fail-Closed Session Lock Manager
*   **Proposed Changes**: Hashes 4-digit PINs with 16-byte random salt and `PBKDF2WithHmacSHA256` (100,000 iterations), persists hash/salt in Android Keystore-backed `EncryptedSharedPreferences`, exposes `StateFlow<Boolean> isAdultUnlocked` (always `false` on cold start), registers a `ProcessLifecycleOwner` observer to auto-lock on `ON_STOP`, and enforces a 15-minute inactivity auto-lock timer.

#### 11. `feature/catalog/`, `feature/player/`, `feature/playlists/`, `feature/settings/` (Create)

*   **Type / Scope**: Shared Presentation StateHolders & ViewModels
*   **Proposed Changes**: Implement platform-agnostic Hilt ViewModels consumed by both `:app-mobile` and `:app-tv`: `HomeViewModel` (active playlist chip, hero item, Continue Watching, Live/Movies/Series rows), `CatalogBrowseViewModel` (Paged Live/Movie/Series + group drawer), `DetailViewModel` (lazy metadata fetch + season/episode selector + M3U/JSON scraper stream resolution), `SearchViewModel` (debounced FTS5 Arabic/Latin search with fail-closed Adult filter), `PlayerViewModel` (zapping, track/subtitle selection, resume persistence), `PlaylistsViewModel` (multi-playlist CRUD, import progress, group hide/pin/adult overrides, QR server lifecycle, `providers.json` import), and `AdultPinViewModel` (PIN setup/verify/change).

#### 12. `app-mobile/src/main/AndroidManifest.xml`, `res/xml/network_security_config.xml`, `MobileApp.kt` & Screens (Create)

*   **Type / Scope**: Android Mobile Application Shell (`androidx.compose.material3`)
*   **Proposed Changes**: Declare `minSdk = 26`, Camera permission (for QR scanning), PiP support on `PlayerActivity`, and scoped `network_security_config.xml` (cleartext HTTP for BYOP streams/LAN pairing, HTTPS for metadata APIs). Implement Coil 3 memory/disk cap initializer (10% RAM / 64 MB disk, no disk cache for locked adult URLs) and mobile Compose screens matching Stitch project `14221362671920030543` (`HomeScreen`, `DetailScreen`, `VideoPlayerScreen`, `SearchScreen`, `PlaylistsAndQrScanScreen`, `AdultPinScreen`, `SettingsScreen`).

#### 13. `app-tv/src/main/AndroidManifest.xml`, `res/xml/network_security_config.xml`, `TvApp.kt` & Screens (Create)

*   **Type / Scope**: Android TV Application Shell (`androidx.tv.material3`)
*   **Proposed Changes**: Declare `minSdk = 26`, `android.hardware.touchscreen` `required="false"`, `android.software.leanback` `required="true"`, `LEANBACK_LAUNCHER` intent filter, 320x180 TV banner, and scoped `network_security_config.xml`. Implement 10-foot D-Pad Compose TV screens matching Stitch project `10218187616205325780` (`TvNavigationRail`, `TvHomeScreen`, `TvDetailScreen` with Seasons & M3U/JSON Sources, `TvVideoPlayerScreen` with Quick Channel Zapping Drawer & `CH+`/`CH-` key handling, `TvSearchScreen`, `TvPlaylistsAndQrScreen` with ZXing QR code + USB/SAF file picker fallback, `TvAdultPinScreen` with 3x4 D-Pad keypad, `TvSettingsScreen`).

#### 14. Automated Test & Benchmark Suite across `:core:*` and `:feature:*` (Create)

*   **Type / Scope**: Unit, Stress Benchmark, and Integration Tests
*   **Proposed Changes**:
    *   `core/parser/src/test/.../M3uStreamParserTest.kt`: Verifies `#EXT-X-*` HLS manifest rejection, `Windows-1256` Arabic decoding, noisy title normalization, Arabic/Latin SxxExx series grouping, and a **1,000,000-entry streaming stress test** verifying constant low heap usage.
    *   `core/database/src/androidTest/.../CatalogFtsAndAdultIsolationTest.kt`: Verifies `BundledSQLiteDriver` FTS5 search (`bm25()` + Arabic normalization) on Android 8 (API 26) emulator, generation-swap refresh preserving `user_media_state`, and zero adult leakage when locked.
    *   `core/metadata/src/test/.../MetadataChainTest.kt`: MockWebServer tests for TVmaze → Wikidata → optional TMDB fallback, series-level deduplication, and cache hit behavior.
    *   `core/scraper/src/test/.../JsonScraperEngineTest.kt`: MockWebServer tests for template variable substitution from `MetadataRecord`, CSS/JSONPath/regex extraction, 6-second timeout isolation, and HTTP 403/CAPTCHA `ProviderResult.Blocked` handling.
    *   `core/pairing/src/test/.../TvPairingServerTest.kt` & `core/security/src/test/.../AdultPinManagerTest.kt`: Verifies single-use token expiry, payload upload parsing, PBKDF2 PIN hashing, and `ON_STOP` auto-lock.

#### 15. `README.md` (Create)

*   **Type / Scope**: Project Documentation
*   **Proposed Changes**: Document Gradle build commands for `:app-mobile` and `:app-tv` sideloaded APKs, `providers.json` schema reference, optional TMDB/Trakt configuration, and Android 8 TV box verification checklist.

### Verification Plan

*   **Compilation/Build**:
    *   `cmd /c ".\gradlew.bat :app-mobile:assembleDebug :app-tv:assembleDebug"` (must compile cleanly with zero warnings treated as errors in `:core:*`).
    *   Release AAB ABI split check: `cmd /c ".\gradlew.bat :app-tv:bundleRelease :app-mobile:bundleRelease"`.
*   **Unit Tests**:
    *   `cmd /c ".\gradlew.bat testDebugUnitTest"` covering parser (including 1,000,000-line streaming memory assertion), normalizer, metadata chain, JSON scraper engine, pairing server, and PIN security.
*   **Static Analysis & Linting**:
    *   `cmd /c ".\gradlew.bat lintDebug"` verifying no forbidden `material3` imports inside `:app-tv`, no `tv.material3` imports inside `:app-mobile`, RTL lint compliance, and Android API 26 compatibility checks.
*   **Test Coverage Requirement**:
    *   85%+ branch coverage on `:core:parser`, `:core:database` (DAOs), `:core:scraper`, `:core:metadata`, and `:core:security`.
*   **E2E / Android 8 Device & Emulator Verification**:
    *   Run `:core:database:connectedDebugAndroidTest` on an **Android 8.0 (API 26) Android TV emulator** configured with 1.5 GB RAM to verify `BundledSQLiteDriver` FTS5, 1,000,000-entry import without OOM or `SQLiteFullException`, active heap < 150 MB via Android Profiler, QR local HTTP pairing from a phone browser, Adult PIN fail-closed isolation, and Media3 AC-3/HLS playback.

--------------------------------------------------------------------------------

*Drafted with EGM*
