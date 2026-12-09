# Globe IPTV — Android Mobile & Android TV M3U/M3U8 Application

* **Author:** Gamal Farag
* **Date:** 2026-12-09

## Overview

Globe IPTV is a 100% free, personal-use (sideloaded, non-Google-Play) native Android IPTV and media client built in Kotlin with Jetpack Compose (`:app-mobile`), Compose for TV (`:app-tv`), and AndroidX Media3 (ExoPlayer) targeting Android 8.0 (API 26) and newer. Both app modules share `:core:*` business logic, database, streaming parser, and design tokens under one dark visual theme—`Globe — Cinematic Streaming` (Stitch project `14221362671920030543`, `#0A0A0F` near-black canvas, `#00E5FF` electric cyan accent, `Red Hat Display` + `Inter` for LTR, and `Tajawal` for Arabic RTL)—with full RTL and LTR support.

Users can add and manage multiple M3U and M3U8 subscriptions, push playlist URLs or files from a phone to a TV via a QR code without typing on a remote, lock an Adult Section behind a PIN, and browse movie/series catalogs enriched lazily from free metadata providers (TVmaze, Wikidata, and free non-commercial TMDB/Trakt). In addition to M3U/M3U8 playback, a JSON-configured provider/scraper layer receives normalized metadata (title, year, IDs, season/episode) from the free metadata chain to search user-configured streaming sources without recompiling the app when site URLs or selectors change. The primary v1 benchmark is importing, indexing, and browsing up to 1,000,000 combined entries (Live TV channels, Movies, and Series episodes) on a standard low-end Android 8 TV box (1–2 GB RAM, 8 GB eMMC flash) without memory crashes or UI freezes.

## Analysis

### Ideal Final Result (IFR)

A user scans a TV QR code with any phone (even without installing Globe Mobile), imports multiple raw M3U/M3U8 playlists totaling up to 1,000,000 entries, and within seconds browses and searches an editorial catalog in Arabic (RTL) or English (LTR)—staying under ~150 MB RAM on a 1 GB Android 8 TV box—where Live TV zaps quickly, Series auto-group into seasons, TMDB/Trakt metadata loads only for items the user actually inspects, and Adult entries remain structurally invisible across every screen and search query until unlocked by PIN.

### Core Contradictions, Catalog Patterns & Secondary Trade-offs

1. **1,000,000-Entry Scale vs. Android 8 (API 26) Hardware Limits (`Segmentation + Intermediary + Prior Action`)**
   * **Problem:** Android 8.0 ships system SQLite `3.18.2` with FTS5 disabled at compile time—calling Room `@Fts5` against the default framework driver crashes with `SQLiteException: no such module: FTS5`. Budget Android 8 TV boxes also have 1–2 GB RAM (128–256 MB Java heap) and 8 GB eMMC flash (~2.5–3.5 GB free). Reading a 200–400 MB M3U file into memory or duplicating 1M titles inside an internal-content FTS table triggers `OutOfMemoryError` or `SQLiteFullException`.
   * **Mechanism:** Parse playlists as a byte stream using Okio `BufferedSource` (detecting `#EXT-X-*` HLS media manifests vs `#EXTINF` catalog playlists, and auto-detecting UTF-8 vs `Windows-1256` Arabic encoding), write in chunked 2k–5k row transactions into Room backed by `androidx.sqlite:sqlite-bundled` (`BundledSQLiteDriver`) with an **external-content FTS5 table** (`content='media_entries'`), pre-normalize Arabic/Latin search keys (`أ/إ/آ -> ا`, `ى -> ي`, `ة -> ه`), collapse flat episodes into a `series_summary` table during import, pre-check free disk space via `StatFs`, and serve lists through Paging 3 with a capped `maxSize` plus strict Coil and ExoPlayer buffer limits.
   * **Secondary Trade-off:** Bundling SQLite adds ~2.5–3.5 MB per CPU ABI (mitigated via Android App Bundle ABI splits). Import-time series grouping can mis-split inconsistent provider naming (mitigated via title normalization and manual group override).

2. **Free VOD Metadata vs. Rate Limits, Key Management & Latency (`Asymmetry + Consolidation`)**
   * **Problem:** Raw M3U/M3U8 entries contain only stream URLs, titles, `group-title`, `tvg-logo`, and `tvg-id`. Eagerly enriching 300k+ VOD entries against any remote API takes hours and triggers rate-limit bans. Relying solely on a single shared TMDB key also creates a single-point bottleneck.
   * **Mechanism:** Import raw M3U entries immediately using `tvg-logo` and parsed titles. Use a pluggable **Lazy Metadata Provider Chain** that fetches only for the visible viewport, opened detail screens, and favorites, cached by `(normalized_title, year, content_type)` at the series level (100 episodes = 1 lookup):
     * **TVmaze API (Series & Episodes):** Free, CC BY-SA 4.0, **no API key required**, ≥20 requests / 10 seconds per user IP (zero shared-key bottleneck).
     * **Wikidata / Wikipedia REST API (Movies & Arabic Summaries):** Free, CC0 public domain, **no API key required**, strong Arabic coverage.
     * **TMDB (non-commercial) & Trakt (optional/secondary):** Permitted since Globe IPTV is 100% free and non-commercial (with mandatory TMDB attribution in UI).
     * **Fanart.tv (optional artwork fallback):** High-resolution logos/posters.
   * **Secondary Trade-off:** Posters and ratings fill in briefly while scrolling (mitigated by locking the `2:3` card aspect ratio and crossfading). Users cannot sort an un-fetched 1M catalog globally by external rating (mitigated by local sorting by year, title, or recency).

3. **Zero-Typing QR Phone-to-TV Onboarding vs. Home Wi-Fi Isolation (`Self-Service + Inversion`)**
   * **Problem:** mDNS (`.local`) fails across mesh nodes and 2.4/5 GHz band splits, local LAN HTTP fails under router AP/Client isolation or phone VPNs, and requiring Globe Mobile to be installed before setting up the TV adds friction.
   * **Mechanism:** While the TV pairing screen is open, the TV runs an ephemeral local HTTP server (`0.0.0.0`) and displays a QR code containing its direct LAN IP, port, and a single-use 5-minute token (`http://<lan-ip>:<port>/pair?t=<token>`). Any phone camera opens a lightweight mobile web form to paste M3U URLs or upload local `.m3u` files; Globe Mobile also scans natively with explicit Wi-Fi `Network` binding.
   * **Secondary Trade-off:** Requires cleartext LAN HTTP permission and a temporary local port (mitigated by single-use token, 5-minute TTL, and shutting down the server immediately after submission). AP-isolated routers still block LAN traffic (mitigated by surfacing a clear diagnostic plus a local USB/file-picker fallback on TV).

4. **Shared Stitch Identity vs. Incompatible Mobile/TV Toolkits (`Separation + Adapter Pattern`)**
   * **Problem:** `androidx.compose.material3` and `androidx.tv.material3` cannot be mixed in the same Compose tree without breaking focus and styling. Furthermore, Stitch project `14221362671920030543` currently contains only 5 mobile (`390px`) screens (`Home`, `Movie Detail`, `Video Player`, `Search`, `Adult Section`) and zero TV, Series Detail, Live TV browser, Playlist Manager, QR Pairing, or PIN setup screens. Subtle tonal differences (`#16161F` vs `#0A0A0F`) also disappear from 10 feet without explicit `#00E5FF` focus rings and overscan margins (`27dp` vertical / `48dp` horizontal).
   * **Mechanism:** Share all data, parser, Media3, design token (`#0A0A0F`, `#121218`, `#16161F`, `#1F1F2B`, `#00E5FF`), and ViewModel logic in `:core:*` modules, and isolate thin UI shells in `:app-mobile` (`material3`) and `:app-tv` (`tv.material3`). Keep player seekbars and `-10s/+10s` controls in LTR temporal direction even when app chrome mirrors to RTL.
   * **Secondary Trade-off:** Each screen has two thin UI implementations, though ~75% of state and logic stays shared.

5. **PIN-Locked Adult Section vs. Unified Flat M3U Catalog (`Fail-Closed Partition`)**
   * **Problem:** A UI-only PIN screen on the Adult tab allows adult entries from the same flat M3U file to leak into global Search (FTS5), Home rows, Watch History, and OS surfaces.
   * **Mechanism:** Flag `is_adult = 1` via group-level heuristics plus user group toggles. Enforce `WHERE is_adult = 0 OR :isAdultUnlocked = 1` inside every Room DAO and FTS5 query. Skip persistent disk caching for adult thumbnails while locked, auto-lock on backgrounding (`ON_STOP`) or inactivity timeout, and store salted PBKDF2/SHA-256 PIN hashes.
   * **Secondary Trade-off:** Obscure provider group names may miss initial heuristics or trigger false positives (mitigated by defaulting to group-level matching and providing a one-tap per-group "Mark as Adult" toggle).

6. **Android 8 Hardware Playback, JSON Scraper Stability & Playlist Refresh**
   * **Media3 on Budget SoCs:** Cheap Android 8 TV boxes often support only one hardware video decoder at a time and lack hardware AC-3/E-AC-3/DTS audio decoders. Enforce a single `ExoPlayer` instance, cap `DefaultLoadControl` buffers (~10–15 MB), bundle the Media3 FFmpeg audio extension, sniff container formats from headers rather than URL extensions, and configure `network_security_config.xml` for cleartext HTTP IPTV streams and custom `User-Agent`/`Referer` headers.
   * **JSON-Driven Metadata-to-Scraper Pipeline:** Hardcoding site scrapers in Kotlin forces a full app rebuild whenever a site changes its domain or HTML layout. Instead, isolate scraping behind a declarative JSON provider schema (`provider.json`: base URL, search template, CSS/JSONPath selectors, headers) that consumes normalized metadata (`title`, `year`, `imdbId`/`tmdbId`/`tvmazeId`, `season`, `episode`) from the free metadata chain. Scrapers run lazily on user detail/play action with strict per-site timeouts and fail cleanly if a site is unreachable or gated by an anti-bot challenge.
   * **State-Preserving Refresh:** Never bind Favorites or Watch History to auto-increment SQLite `rowId`s. Anchor user state to stable keys (`stream_url` hash with fallback `(normalized_title, content_type, season, episode)`) and apply playlist updates via generation-tag swap so browsing stays unblocked during refresh.

## Goals vs. Non-Goals

* **In-Scope Goals (v1):**
  * Native Kotlin Android app supporting Android 8.0+ (API 26+) on Mobile and Android TV.
  * Single dark visual theme (`Globe — Cinematic Streaming` tokens) with full Arabic RTL (`Tajawal`) and English LTR (`Red Hat Display` + `Inter`) support.
  * Multi-subscription Bring-Your-Own M3U and M3U8 management (add via URL, local file, or phone-to-TV QR code; switch, refresh, hide/pin groups).
  * Reliable ingestion, indexing, search, and browsing of up to 1,000,000 combined entries (Live TV, Movies, Series) on standard 1–2 GB RAM Android 8 TV boxes.
  * Lazy viewport/detail metadata enrichment for Movies and Series via a pluggable free provider chain (TVmaze + Wikidata + optional non-commercial TMDB/Trakt) with local caching and series-level deduplication.
  * JSON-configured, metadata-driven scraper provider engine (takes normalized metadata from the free metadata chain to resolve stream candidates from user-defined JSON source configs, updatable without recompiling the APK).
  * Android TV 10-foot and subscription-management screens generated in dedicated Stitch project `10218187616205325780` (`Globe IPTV — Android TV`, linked to mobile project `14221362671920030543`) under the `Globe — Cinematic Streaming` / `Dark Cinema Minimalism` design tokens.
  * Fail-closed PIN-locked Adult Section enforced at the database query layer.
  * Media3 ExoPlayer playback with software audio decoding fallback (AC-3/E-AC-3/DTS), audio/subtitle track selection, and TV D-Pad channel zapping.
* **Out-of-Scope Non-Goals (v1):**
  * Multiple selectable themes or custom skin engines.
  * XMLTV EPG program grid (deferred; Live TV uses favorites, recents, group browser, and quick zapping in v1).
  * Xtream Codes API or Stalker/MAC portals (M3U/M3U8 only in v1).
  * PVR / stream recording, multi-view split screen, Chromecast, cloud account sync across devices, and iOS.
  * Google Play Store distribution (personal-use sideloaded APK/AAB distribution).
  * Hardcoded Kotlin site scrapers or automated CAPTCHA/anti-bot bypasses (sources are strictly declarative JSON configs that report blocks cleanly).

## Alternatives Weighed

1. **Packaging: Split App Modules (`:app-mobile` + `:app-tv`) vs. Single Universal APK**
   * *Selected (`:app-mobile` + `:app-tv` sharing `:core:*`):* Confirmed by author. Keeps the TV APK small on 8 GB Android TV boxes and avoids mixing incompatible `material3` and `tv.material3` toolkits.
2. **SQLite Engine on API 26: `androidx.sqlite:sqlite-bundled` (FTS5) vs. System SQLite (FTS4)**
   * *Weighed:* System SQLite on Android 8 lacks FTS5 (`SQLiteException` at runtime) and varies across vendor ROMs. FTS4 avoids the ~3 MB/ABI binary cost but drops `bm25()` relevance ranking and `trigram` substring search. `sqlite-bundled` with external-content FTS5 + AAB ABI splits is selected for predictable 1M-row search.
3. **Metadata Enrichment: Pluggable Free Chain (TVmaze + Wikidata + Optional TMDB/Trakt) vs. TMDB-Only / Eager Import**
   * *Rejected (Eager Import):* Unviable under rate limits (21+ hours for 300k items) and burns flash/battery on Android 8 TV boxes.
   * *Selected (Lazy Free Provider Chain):* Uses keyless TVmaze (series/episodes, CC BY-SA, ≥20 req/10s per IP) and Wikidata/Wikipedia (movies + Arabic summaries, CC0), with non-commercial TMDB/Trakt as optional enrichers since the app is 100% free.
4. **QR Onboarding Transport: TV-Hosted Micro Web Portal + Companion App vs. Companion-App-Only**
   * *Weighed:* Hosting an ephemeral HTTP form on the TV lets any phone camera push M3U URLs/files while still supporting 1-tap sharing from Globe Mobile, plus USB/file-picker fallback on AP-isolated routers.
5. **Multi-Playlist View: Unified Catalog with Playlist Filter Chip vs. Strict Per-Playlist Isolation**
   * *Weighed:* Merging active playlists by default with a top-level filter chip (`All` or specific playlist) lets users search across subscriptions while keeping `playlist_id` provenance so disabling or deleting a playlist removes its rows cleanly.
6. **Built-in Streaming Website Scrapers: Declarative JSON Provider Configs vs. Hardcoded Kotlin Scrapers vs. Excluding Scrapers**
   * *Selected (Declarative JSON Provider Configs):* Confirmed by author for personal-use sideloaded distribution (not targeting Google Play). The free metadata chain (TVmaze + Wikidata + free TMDB/Trakt) feeds normalized title/year/ID metadata into JSON-defined provider configs, allowing domain or selector updates without rebuilding the APK. Hardcoded Kotlin scrapers were rejected due to high rebuild/maintenance overhead.

## Key Decisions & Staging for Next Steps

* **Resolved Decisions Carried Forward to `/egm-draft`:**
  * 100% free, personal-use (sideloaded) native Android app (`Kotlin` + `Jetpack Compose` + `Media3 ExoPlayer` + `Room` + `BundledSQLiteDriver` external-content FTS5 + `Paging 3`) targeting Android 8.0+ (API 26+).
  * Split `:app-mobile` (`material3`) and `:app-tv` (`tv.material3`) modules sharing `:core:*` business logic, parser, DB, Media3, metadata chain, JSON scraper engine, and design tokens.
  * Single theme (`Globe — Cinematic Streaming` YAML/JSON tokens: `#0A0A0F`, `#121218`, `#16161F`, `#1F1F2B`, `#00E5FF`) with full RTL (`Tajawal`) / LTR (`Red Hat Display` + `Inter`) support, spanning Mobile Stitch project `14221362671920030543` and Android TV Stitch project `10218187616205325780`.
  * Lazy, series-deduplicated free metadata provider chain (TVmaze + Wikidata + free non-commercial TMDB/Trakt) feeding an isolated JSON-configured scraper engine.
  * TV-hosted ephemeral local HTTP QR pairing portal (works with any phone browser + Globe Mobile, plus USB/local-file fallback) and fail-closed DAO-level Adult PIN isolation.
