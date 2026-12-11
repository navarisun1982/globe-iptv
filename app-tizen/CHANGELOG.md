# 0.1.1 — remote navigation update

User report: 0.1.0 installed and loaded the catalog on Samsung UA65U8000FUXZN, but the top content-type selector trapped remote focus.

- Focus now starts on the first movie or episode card when a catalog loads.
- Native select controls are replaced with remote-operated choice dialogs. Up/Down changes the highlighted choice; OK selects it; Back closes the dialog and returns to its trigger.
- Down exits the top filter bar into the movie grid. Up from the first row returns to the filter.
- Samsung numeric key codes are accepted even when the keyboard event does not include a recognized key name.
- OK activates the focused button once. Replacing a loading dialog preserves the original movie card for Back navigation.
- Grid navigation respects physical directions, row boundaries and the side menu in both Arabic and English.
- Application/package identifiers and local storage keys are retained for an in-place update signed with the existing certificate.
- Default `providers.json` URL now tracks `main` instead of a pinned tag for automatic provider updates.
- AVPlay `setDisplayRect` adapts to 720p/1080p TV viewports instead of hardcoding `1920x1080`.
- Added Tizen 6.0 (Chromium 76) CSS fallbacks for `inset: 0`, `float: inline-end`, and `aspect-ratio`.
- Added best-effort static extraction fallback for `webview_sniffer` providers with search templates, clean reporting for `kisskh`, and graceful `Referer` handling for M3U playlists.

Validation: the regression reproduced the old `SELECT#catalog-type` focus trap before the change, then passed after the update. The remote tests include a keyboard-only path through film details and source selection to mocked AVPlay. They use deterministic DOM rectangles and mock video playback. The updated build still needs confirmation on the user's TV; video decoding and stream availability are not established by these checks.
