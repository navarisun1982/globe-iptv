# Privacy Policy — Globe IPTV

**Last Updated:** December 2026

Globe IPTV ("the App") is a media player and personal watch-history tracker for Android Mobile, Android TV, and Samsung Tizen TV. We respect your privacy and collect as little data as possible.

## 1. Trakt.tv Integration & Data Usage
When you voluntarily choose to sign in with your **Trakt.tv** account via Trakt's Device Code OAuth flow:
- **What we access:** Your Trakt username, watched history, playback progress (Continue Watching / Up Next), watchlist, personal & popular lists, upcoming show calendar, recommendations, ratings, and viewing statistics.
- **How it is transmitted:** All Trakt API requests are sent **directly from your device** to `https://api.trakt.tv` over HTTPS. Globe IPTV does **not** proxy, log, or store your Trakt OAuth tokens or Trakt watch history on any developer server.
- **Local storage:** Your Trakt OAuth access token, refresh token, and cached watch status are stored **locally on your device only** (Android SharedPreferences / Room database or Samsung Tizen localStorage).
- **Revoking access:** You can disconnect your Trakt account at any time inside **Settings → Trakt.tv Sync → Disconnect**, which immediately deletes your stored tokens from the device. You can also revoke Globe IPTV directly from your Trakt account settings at https://trakt.tv/oauth/authorized_applications.

## 2. Local Playlists & Playback Data
- User-added playlists, favorites, local watch history, and app preferences are stored locally on your device.
- Globe IPTV does not sell, rent, or share user data with third-party advertisers or data brokers.

## 3. Third-Party Services
- **Trakt.tv:** Used for optional account sign-in, scrobbling, and watch-history sync. Subject to [Trakt's Privacy Policy](https://trakt.tv/privacy).
- **TMDB (The Movie Database):** Used for movie/series posters, metadata, and episode details. Subject to [TMDB's Privacy Policy](https://www.themoviedb.org/privacy-policy).

## 4. Contact & Data Deletion
For any privacy questions or data deletion requests, please open an issue on our GitHub repository:
https://github.com/navarisun1982/globe-iptv/issues
