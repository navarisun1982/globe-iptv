# Globe IPTV — خطة التطوير الشاملة للإصدار القادم (`v1.3.5.0`) + أمر التنفيذ

> **تاريخ التوثيق:** 2026-12-11
> **آخر إصدار منشور:** `v1.3.4.6` (`versionCode = 24`) — [GitHub Release](https://github.com/navarisun1982/globe-iptv/releases/tag/v1.3.4.6)
> **آخر Commit على `main`:** `3f0fbb2`
> **مسار المشروع:** `e:\Antigravity Projects\IPTV`
> **الريبو:** `https://github.com/navarisun1982/globe-iptv`
> **ملف المصادر الحي (`providers.json`):** `https://raw.githubusercontent.com/NavariSun1982/globe-iptv/main/providers.json` (25 مصدر مفعّل / 60 إجمالي)
> **ملف التحديثات OTA (`update.json`):** `https://raw.githubusercontent.com/NavariSun1982/globe-iptv/main/update.json`
> **Cloudflare Worker الحي:** `https://globe-iptv-tmdb-proxy.navarisun.workers.dev` (مربوط بـ D1 + `GITHUB_TOKEN` لـ Provider Lab)
> **جهاز الاختبار المتصل عبر ADB:** `RMX5010` (`com.globeiptv.mobile`، مسار `adb.exe`: `C:\Users\gfara\AppData\Local\Android\Sdk\platform-tools\adb.exe`)

---

## 1. ما تم إنجازه وتثبيته بالفعل في `v1.3.4.6` (نقطة البداية)

- **الهوية البصرية (Mobile + Android TV):**
  - لوجو النيون الأزرق السماوي (`G + Play`) كـ Adaptive Icon + Round Icon (`mdpi` -> `xxxhdpi`) + بانر Android TV (`640×360`).
  - شاشة **Animated Splash Screen** بحلقات نيون دوّارة + نبض إضاءة + Spring bounce + صوت افتتاحي خفيف (`globe_splash_chime.wav`) بدون وميض أبيض.
- **المشغل والترجمة (Media3 ExoPlayer):**
  - إصلاح الـ Seek Forward / Rewind وسحب الـ Slider (حذف هيدر `Range: bytes=0-` الملتقط من WebView عبر `sanitizePlaybackHeaders` + `SeekParameters.CLOSEST_SYNC` + Back-Buffer 15 ثانية).
  - منع رسائل الـ Error المؤقتة (`DefaultLoadErrorHandlingPolicy(4)` + إعادة اتصال تلقائية مرتين + مسح الخطأ عند `STATE_READY`).
  - مزامنة زر Play/Pause مع `playWhenReady || isPlaying` وإخفاء أزرار الوسط أثناء الـ Buffering.
  - إصلاح الترجمة الأوتوماتيك والمحلية بتغليف `OkHttpDataSource` داخل `DefaultDataSource.Factory(context, httpDsFactory)` + Chrome UA لـ OpenSubtitles v3 + تنظيف أكواد `{\an8\fad...}` و `<font>`.
- **الكتالوج والأقسام:**
  - الترتيب بالأحدث دائماً (`primary_release_date.desc` / `first_air_date.desc` مع استبعاد الأعمال المستقبلية غير المعروضة) وتقريب التقييمات لرقم عشري واحد (`5.7`، `8.4`).
  - عدد المواسم والحلقات الحقيقي من TMDB (`S1/8`, `E1/30`).
  - إزالة قسم **Adult** نهائياً وإضافة قسمي **هندي (`Indian`)** و **تركي (`Turkish`)** في Mobile و TV.
- **المحرك والمصادر:**
  - 2-Hop Episode Resolver + إعادة البحث العربي بدون همزات (`أ/إ/آ -> ا`) + الاستخراج متعدد السيرفرات بالتوازي (حتى 4 سيرفرات لكل موقع) + Categories chips في Provider Lab + **25 مصدر مفعّل** على `main` (بما فيها `WeCima`, `WeMyCima`, `CimaLight1`, `Esheeq3sk`, `AhwakTV`, `TopCenima`, `Akwam.my`, `MySeed`, `Fussshaaar`, `TukTukCinemas`, `Laroza`, `NoTorrent`, `VidLink`, `VidFast`, `VidRock`, `KissKH`, `Asia2TV`, `AraDramaTV`, `GogoAnime`).

---

## 2. إجابات الاستفسارات والقرارات المعتمدة من صاحب المشروع

| البند / الاستفسار | القرار النهائي والإجابة الفنية |
|---|---|
| **إخفاء الـ Providers عن المستخدم العادي** | **موافق:** المستخدم العادي لا يرى قائمة المصادر أو `JSON Scraper Manager` في الإعدادات (تظهر للـ **Admin فقط** بعد تسجيل الدخول)، بينما التطبيق يسحب `providers.json` تلقائياً في الخلفية (Auto-Sync كل 12 ساعة + عند التشغيل الأول). |
| **التبديل السريع بين السيرفرات + الجودة من داخل الـ Player** | **موافق بشرط صارم:** عدم كسر أو التأثير على استقرار الـ Player الحالي (الـ Seek، الـ Auto-Reconnect، والترجمة). |
| **إيماءات اللمس (Gesture Controls: سطوع/صوت/Double-Tap)** | **مرفوض نهائياً:** لا يتم تنفيذ هذا الخيار. |
| **قائمة الحلقات الفعلية بأسمائها وصورها** | **موافق جداً:** جلب تفاصيل الموسم من TMDB `/tv/{id}/season/{s}` وعرض كروت الحلقات (صورة + اسم الحلقة + رقمها + ملخص + علامة المشاهدة) مع زر `Next Episode`. |
| **مزامنة المفضلة وأكمل المشاهدة بين الموبايل والـ TV (Cloud Sync)** | **موافق بشرط الدخول بنفس الحساب:** **هل تكبّر الداتابيز وتكلف؟** لأ — Cloudflare D1 Free Tier مجانية تماماً (**\$0/شهر**: 5 GB تخزين + 5 مليون قراءة/يوم + 100 ألف كتابة/يوم). بيانات المستخدم الواحد ~5–20 KB، يعني 5 GB تكفي **+250,000 مستخدم مجاناً**. |
| **مصدر ترجمة احتياطي بجانب OpenSubtitles** | **موافق بشرط:** يكون مصدر **موثوق جداً ومفتوح المصدر (Open Source)** بدون كسر أو Scraping مخالف (مثل `OpenSubtitles v3 Stremio` + إضافة مصدر Open-Source موثوق مثل SubDL public/open API أو Subtitles Stremio open-source community addon). |
| **الترتيب الذكي للمصادر (Smart Source Ranking)** | **موافق جداً:** عرض بادج واضح (الجودة `4K`/`1080p`/`720p`/`HLS` + اللغة/مترجم عربي مقابل أصلي) وترتيب الأعلى جودة والأسرع في القمة. |
| **دعم التحميل للمشاهدة أوفلاين (Offline Downloads)** | **موافق جداً:** للموبايل باستخدام Media3 `DownloadManager` مع شاشة Downloads لإدارة ومشاهدة الحلقات/الأفلام بدون إنترنت. |
| **القنوات المباشرة (Live TV / M3U)** | **الاستفسار:** هل تعمل وإزاي نجيب ملفات M3U؟ **الإجابة:** نعم تعمل بالفعل داخل ExoPlayer، وأفضل مصدر مجاني ومفتوح المصدر 100% هو **`iptv-org/iptv`** على GitHub (`languages/ara.m3u` للعربي، `countries/eg.m3u` لمصر، `index.m3u` للعالمي) — سنضيف زر **"Load Free Public Channels"** بضغطة واحدة في Live TV / Playlists. |
| **توحيد التصميم والتحسينات بين Android Mobile و Android TV** | **موافق جداً:** نقل كل تحسينات `MobilePlayerScreen` (الـ `playWhenReady`, إخفاء أزرار الوسط أثناء الـ Buffering, التبديل السريع بين السيرفرات، قائمة الحلقات المرئية، الترتيب الذكي) إلى `TvPlayerScreen` و `TvDetailScreen` في `app-tv`. |
| **إعداد Release Keystore ثابت** | **موافق:** إنشاء `globe-release.keystore` محلي (مضاف في `.gitignore` وموثّق في `local.properties` فقط — لا يُرفع على Git أبداً) وتوقيع نسختي Mobile و TV Release به لضمان استمرار تحديثات OTA بسلاسة مستقبلية. |

---

## 3. خطة التنفيذ المرحلية لـ `v1.3.5.0` (خطوة بخطوة — لا تنتقل للخطوة التالية قبل اختبار الحالية)

### المرحلة 1: Auto-Sync لـ `providers.json` + إخفاء إدارة الـ Providers عن المستخدم العادي
- إضافة `AutoSyncProviders` عند تشغيل التطبيق (في الخلفية عبر `ScraperRepository` كل 12 ساعة أو عند أول تشغيل إذا كانت القائمة فارغة) من `https://raw.githubusercontent.com/NavariSun1982/globe-iptv/main/providers.json`.
- في `MobileSettingsScreen` و `TvSettingsScreen`: إظهار بطاقة `JSON Scraper Manager` فقط عندما يكون `settings.isAdminSignedIn == true` (المستخدم العادي لا يرى أي إعدادات للمصادر، وكل شيء يعمل تلقائياً في الخلفية).
- **التحقق:** اختبارات `:core:scraper:testDebugUnitTest` + تثبيت واختبار حي على الموبايل.

### المرحلة 2: توحيد الـ Player (Mobile + TV) + In-Player Source Switcher & Quality Selector
- إضافة زر **`Sources`** في شريط الـ Player العلوي (Mobile + TV) يفتح قائمة المصادر المتاحة (`StreamFailoverQueue`) للتبديل الفوري بين السيرفرات عند نفس `currentPositionMs` بدون الرجوع بـ Back وبشرط عدم المساس باستقرار الـ Seek والترجمة.
- إضافة زر **`Quality`** لروابط HLS (`.m3u8`) / DASH (`.mpd`) متعددة الجودات لاختيار (`Auto / 1080p / 720p / 480p`) عبر `TrackSelectionParameters`.
- توحيد `TvPlayerScreen` مع `MobilePlayerScreen` (`playWhenReady || isPlaying`، إخفاء أزرار الوسط أثناء الـ Buffering، `500ms` slider refresh، `seekStepSeconds`).
- **التحقق:** اختبارات `:core:player:testDebugUnitTest` + اختبار حي على الموبايل (التبديل بين سيرفرين أثناء التشغيل + Seek + Subtitle).

### المرحلة 3: قائمة الحلقات الفعلية (Visual Episode Picker) + Next Episode
- إضافة `fetchSeasonEpisodes(tmdbId, season, language)` في `TmdbProxyClient` لجلب `/tv/{id}/season/{s}` (رقم الحلقة، الاسم، الصورة `still_path`، الملخص، المدة).
- عرض كروت الحلقات في شاشة تفاصيل المسلسل في **Mobile** و **Android TV** (مع علامة "تمت المشاهدة" للحلقة) + زر **`Next Episode`** داخل الـ Player في آخر 45 ثانية من الحلقة.
- **التحقق:** اختبارات `:core:metadata:testDebugUnitTest` + اختبار حي على مسلسل عربي ومسلسل أجنبي.

### المرحلة 4: الترتيب الذكي للمصادر (Smart Source Ranking) + مصدر ترجمة احتياطي Open-Source
- تحسين بطاقة كل مصدر في `MobileSourcesScreen` و `TvSourcesScreen` ببادج واضح: الجودة (`4K`/`1080p`/`720p`/`HLS`) + اللغة/مترجم عربي + ترتيب السيرفرات الأعلى جودة والأسرع أولاً.
- إضافة مصدر ترجمة احتياطي **Open-Source** بجانب `opensubtitles-v3.strem.io` مع Fallback تلقائي في `GlobePlayerController.fetchOnlineSubtitles`.
- **التحقق:** اختبارات `:core:player` و `:core:scraper` + اختبار حي لترجمة أوتوماتيك على فيلم أجنبي.

### المرحلة 5: المزامنة السحابية (Cloud Sync via Cloudflare D1) بين Mobile و Android TV
- إضافة جدول `user_sync_state` في Cloudflare D1 (`backend/tmdb-proxy`) بـ 2 endpoints محمية بـ JWT (`GET /api/sync/state`, `POST /api/sync/state`) لحفظ ومزامنة: `favorites`, `continueWatching`, `watched`.
- ربط `FavoritesViewModel` و `PlayerViewModel` و `DetailViewModel` بالمزامنة التلقائية عند تسجيل الدخول بنفس الحساب على الموبايل والـ TV.
- **التحقق:** نشر Worker + اختبار تسجيل الدخول بنفس الحساب ومزامنة المفضلة وأكمل المشاهدة.

### المرحلة 6: Live TV السريع (`iptv-org/iptv`) + Offline Downloads + Release Keystore وإصدار `v1.3.5.0`
- إضافة زر **"Load Free Public Channels (Arabic / Egypt / Global)"** في شاشة Live TV / Playlists يجلب قوائم `iptv-org/iptv` المفتوحة المصدر بضغطة واحدة.
- تنفيذ **Offline Downloads** للموبايل عبر Media3 `DownloadManager` مع شاشة Downloads بسيطة.
- إنشاء **`globe-release.keystore`** ثابت (في `.gitignore` + إعداد `signingConfigs` في `app-mobile` و `app-tv` عبر `local.properties`) وبناء **Release APKs** الموقّعة (`v1.3.5.0`, `versionCode = 25`) ورفعها على GitHub Releases + تحديث `update.json`.

---

## 4. أمر التنفيذ الجاهز لبدء المحادثة الجديدة (انسخه والصقه كما هو)

```text
أنا شغال على مشروع Globe IPTV في المسار:
e:\Antigravity Projects\IPTV

اقرأ ملف الخطة الكاملة أولاً قبل ما تعمل أي حاجة:
e:\Antigravity Projects\IPTV\PLAN_v1.3.5.0.md

المطلوب نبدأ تنفيذ خطة v1.3.5.0 خطوة بخطوة (مرحلة بمرحلة، وماتنتقلش للمرحلة اللي بعدها غير بعد ما نختبر الحالية ونأكد إنها شغالة 100% على موبايلي المتصل بـ USB ADB جهاز RMX5010):

ابدأ الآن بالمرحلة 1 فقط:
1. تفعيل Auto-Sync تلقائي لملف providers.json في الخلفية عند تشغيل التطبيق (كل 12 ساعة + عند أول تشغيل).
2. إخفاء إعدادات وإدارة الـ Providers (JSON Scraper Manager) نهائياً عن المستخدم العادي، وتظهر فقط للـ Admin بعد تسجيل الدخول (في Mobile و Android TV).
3. تشغيل اختبارات الوحدة وتثبيت النسخة على موبايلي RMX5010 للاختبار الحي، وبعد ما أؤكد لك ننتقل للمرحلة 2.
```
