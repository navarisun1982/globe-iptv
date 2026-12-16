# Globe IPTV — Android Mobile, Android TV & Samsung Tizen TV

Native Kotlin multi-module IPTV application targeting **Android 8.0+ (API 26+)** on both **Android Mobile (`:app-mobile`)** and **Android TV (`:app-tv`)**, plus an official **Samsung Tizen TV (`app-tizen/`)** web edition using Samsung's native **AVPlay** engine — all styled with the dark **Globe — Cinematic Streaming / Dark Cinema Minimalism** theme (`#0A0A0F` canvas, `#00E5FF` electric cyan accent) and full **Arabic (RTL) / English (LTR)** support.

## Downloads / التحميل

All platforms are published together in the **[Latest Release (`v1.3.5.0`)](https://github.com/navarisun1982/globe-iptv/releases/tag/v1.3.5.0)**:

- **Android Mobile:** [Globe_IPTV_Mobile_Universal.apk](https://github.com/navarisun1982/globe-iptv/releases/download/v1.3.5.0/Globe_IPTV_Mobile_Universal.apk) · [Globe_IPTV_Mobile_ARM64.apk](https://github.com/navarisun1982/globe-iptv/releases/download/v1.3.5.0/Globe_IPTV_Mobile_ARM64.apk)
- **Android TV:** [Globe_IPTV_Android_TV_Universal.apk](https://github.com/navarisun1982/globe-iptv/releases/download/v1.3.5.0/Globe_IPTV_Android_TV_Universal.apk) · [Globe_IPTV_Android_TV_ARM64.apk](https://github.com/navarisun1982/globe-iptv/releases/download/v1.3.5.0/Globe_IPTV_Android_TV_ARM64.apk)
- **Samsung Smart TV (Tizen 6.0+):** [Globe_IPTV_Samsung_Tizen.wgt](https://github.com/navarisun1982/globe-iptv/releases/download/v1.3.5.0/Globe_IPTV_Samsung_Tizen.wgt) — [دليل التثبيت بالعربي (`app-tizen/README_AR.md`)](app-tizen/README_AR.md)

## Architecture Highlights

- **Split App Shells, Shared Core:** `:app-mobile` (`material3`) and `:app-tv` (`tv.material3` + `Leanback`) share `:core:*` and `:feature:*` modules without mixing incompatible Material toolkits.
- **1,000,000-Entry Android 8 Engine:** Okio streaming M3U/M3U8 parser (`:core:parser`) with `Windows-1256`/UTF-8 sniffing, `#EXT-X-*` HLS manifest guard, `StatFs` free-space pre-check, `BundledSQLiteDriver` + external-content FTS5 (`:core:database`), and Paging 3 (`maxSize = 240`).
- **Free Metadata Chain → JSON Scraper Pipeline:** Lazy series-deduplicated metadata via keyless **TVmaze** and **Wikipedia/Wikidata** (`:core:metadata`) feeding declarative `providers.json` scraper configs (`:core:scraper`) with 6s timeouts and clean anti-bot block reporting.
- **Zero-Typing Phone-to-TV QR Pairing:** Ephemeral TV-hosted Ktor CIO LAN HTTP portal (`:core:pairing`) with 5-minute single-use token so any phone camera can send M3U URLs or `providers.json`.
- **Fail-Closed Adult PIN:** Salted `PBKDF2WithHmacSHA256` PIN (`:core:security`), DAO-level `is_adult` filtering on every query and FTS5 join, and `ON_STOP` auto-lock.

## Build & Test Commands (Windows)

```powershell
# Build Mobile & Android TV Debug APKs
cmd /c ".\gradlew.bat :app-mobile:assembleDebug :app-tv:assembleDebug"

# Run Unit Tests (including 1,000,000-entry streaming stress test & JSON scraper tests)
cmd /c ".\gradlew.bat testDebugUnitTest"
```

## Trakt Attribution & Notice

This product uses the [Trakt](https://trakt.tv) API to provide optional user watch-history sync, real-time scrobbling, Continue Watching / Up Next tracking, Watchlist, Calendar, Lists, Ratings, and Stats, **but is not endorsed or certified by Trakt**.

This product also uses the TMDB API for movie and TV show metadata, **but is not endorsed or certified by TMDB**.

## Privacy Policy

See [PRIVACY.md](https://github.com/navarisun1982/globe-iptv/blob/main/PRIVACY.md).
