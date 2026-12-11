# Globe IPTV — Samsung Tizen Edition (0.1.1)

Main repository: https://github.com/navarisun1982/globe-iptv

Author: Gamal Farag.

This is the Tizen Web application port of Globe IPTV, built with Samsung's native AVPlay API (not a repackaged Android APK). Its feature set is currently lighter than the Android v1.3.5.0 release; see `README_AR.md` for details.

## Build

Python 3, standard library only:

```sh
python3 build.py
```

This creates an **unsigned** WGT. Apps2Samsung's custom-file installer can provision a certificate and re-sign it for the owner's TV. Alternatively, import the `app` directory in Tizen Studio, select the Samsung TV profile, create a Samsung certificate covering the TV's DUID, and build a signed Web package. The manifest targets Tizen 6.0+ TVs.

Application ID: `GlobeTV001.GlobeIPTV`; package ID: `GlobeTV001`.

The package contains only static source/assets; no credential, user token, developer certificate, or private key is included.

## Tests

```sh
node --test tests/core.test.cjs
npm install --no-save jsdom fake-indexeddb
node tests/dom.test.cjs
node tests/remote-navigation.test.cjs
```

The DOM tests use fake IndexedDB and an AVPlay mock, with deterministic network fixtures. They do not test native decoding, visual layout, Samsung's IME, certificate issuance or installation. `tests/browser_test.py` is an additional Chromium/Playwright test suite. It requires an actual installed Chromium binary and Python Playwright; the local build environment could not run that suite. Test reports distinguish completed checks from unavailable browser and hardware checks.

## Architecture

- `app/core.js`: URL checks, M3U parsing, source-provider configuration and limited resolution, metadata mapping.
- `app/database.js`: IndexedDB channels, generation-based atomic playlist replacement. Failed imports discard their staging generation and retain the active list.
- `app/player.js`: AVPlay adapter; HTML5 fallback for development previews. Playback callbacks are generation-gated so a canceled preparation cannot start an old stream.
- `app/app.js`: remote navigation, bilingual UI, catalog, episode selection, local favorites/resume, read-only cloud favorite import.
- `app/config.xml`: Tizen TV manifest and public privileges.

The default metadata backend URL and providers URL were read from the original public source. No live authenticated request was made during development. The metadata backend is runtime-configurable. Changing its origin clears the saved session so an existing bearer token is not sent to a different backend.

Provider modes implemented: standard `stremio_addon`, `json_api`, static `css`, `archive_org`, plus best-effort static `css` fallback for `webview_sniffer` providers that define a search template. Only HTTP(S) streams are offered. Torrent and magnet transports are not supported by this player. Providers requiring runtime JS execution (`webview_sniffer` without static streams, `kisskh`) are reported as needing a TV-compatible endpoint. No remote page scripts are executed by this extractor.

AVPlay playback headers apply `User-Agent` and `Cookie` via AVPlay streaming properties, while optional `Referer`/`Origin` headers from M3U playlists are tolerated gracefully rather than hard-blocking playback. Sources needing other custom/auth headers are reported as incompatible. Embedded track selection does not add external subtitle search, codec support or DRM handling.

Cloud support is deliberately an import action exposed in the UI: only `POST /auth/login` and `GET /api/sync/state` are used. No cloud state is replaced by this build. Full parity, cross-device state synchronization, phone pairing, offline downloads, external subtitles, and real-device validation remain work items.

## Source documentation consulted

- https://developer.samsung.com/smarttv/develop/guides/multimedia/media-playback/using-avplay.html
- https://developer.samsung.com/smarttv/develop/api-references/samsung-product-api-references/avplay-api.html
- https://developer.samsung.com/smarttv/develop/getting-started/setting-up-sdk/creating-certificates.html
- https://github.com/Apps2Samsung/Apps2Samsung/wiki/FAQ
- https://github.com/Apps2Samsung/Apps2Samsung/blob/v3.3.1/Apps2Samsung.Core.Tests/Install/PackageSignerTests.cs


## Navigation regression

See CHANGELOG.md for the reported native-selector trap and the 0.1.1 update. The package ID remains unchanged. tests/remote-navigation.test.cjs covers arrows, numeric-only TV key codes, Arabic/English layout, chooser cancel, restored movie focus, and an OK-only path to mocked playback.
