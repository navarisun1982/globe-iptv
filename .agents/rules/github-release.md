# Globe IPTV — Permanent Project Release Rule

Whenever the user asks to **push / upload / publish an update to GitHub** (e.g., "ارفع", "اعمل تحديث على github", "push update", "release"), ALWAYS execute the full release pipeline automatically — never just a bare `git push` without release builds:

1. **Version Bump:**
   - Increment `versionCode` by `+1` and bump `versionName` (e.g., `1.3.5.3` -> `1.3.5.4`) in both:
     - `app-mobile/build.gradle.kts`
     - `app-tv/build.gradle.kts`
2. **Build All Release Artifacts:**
   - Build signed release Android APKs (skipping buggy AGP `lintVital` detector):
     `cmd /c 'gradlew.bat :app-mobile:assembleRelease :app-tv:assembleRelease -x lintVitalRelease -x lintVitalAnalyzeRelease -x lintVitalReportRelease'`
   - Build the Samsung Tizen `.wgt` package:
     `cmd /c 'python app-tizen/build.py'`
3. **Prepare Release Asset Names:**
   - `Globe_IPTV_Mobile_Universal.apk` (from `app-mobile/build/outputs/apk/release/app-mobile-universal-release.apk`)
   - `Globe_IPTV_Mobile_ARM64.apk` (from `app-mobile/build/outputs/apk/release/app-mobile-arm64-v8a-release.apk`)
   - `Globe_IPTV_Android_TV_Universal.apk` (from `app-tv/build/outputs/apk/release/app-tv-universal-release.apk`)
   - `Globe_IPTV_Android_TV_ARM64.apk` (from `app-tv/build/outputs/apk/release/app-tv-arm64-v8a-release.apk`)
   - `Globe_IPTV_Samsung_Tizen.wgt` (from `app-tizen/dist/Globe_IPTV_Samsung_Test_*.wgt`)
4. **Update `update.json`:**
   - Compute exact lowercase SHA-256 hashes of `Globe_IPTV_Mobile_Universal.apk` (`sha256Mobile`) and `Globe_IPTV_Android_TV_Universal.apk` (`sha256Tv`).
   - Update `versionCode`, `versionName`, `mobileApkUrl`, `tvApkUrl`, `changelogEn`, `changelogAr`, `sha256Mobile`, and `sha256Tv` in `update.json`.
5. **Commit, Push, & Publish GitHub Release:**
   - Commit all changes + version bump + `update.json` and push to `origin main`.
   - Create GitHub Release `v<versionName>` via `gh release create v<versionName> ...` attaching all 5 release assets above.
