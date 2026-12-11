---
title: Globe IPTV Resolver
emoji: 🌐
colorFrom: blue
colorTo: cyan
sdk: docker
app_port: 7860
pinned: false
---

# Globe IPTV — Standalone Multi-Region Resolver

Standalone Stremio-protocol HTTP Resolver for **Globe IPTV** (Samsung Tizen TV, Android TV & Android Mobile).
Hosted independently from Cloudflare so your TMDB/D1 Worker stays 100% isolated.

## Endpoints
- `GET /health` — Service status & cache stats
- `GET /manifest.json` — Stremio Addon manifest
- `GET /stream/movie/:imdbId.json` — Resolved direct HTTP/HLS streams for movies
- `GET /stream/series/:imdbId::season::episode.json` — Resolved direct HTTP/HLS streams for series
- `GET /proxy?url=...&ref=...` — Lightweight header-injecting relay for `Referer`-protected HLS streams on Samsung AVPlay
