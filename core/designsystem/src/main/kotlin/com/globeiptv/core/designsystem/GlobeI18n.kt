package com.globeiptv.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.globeiptv.core.model.AppLanguage
import com.globeiptv.core.model.DefaultPlayerOption
import com.globeiptv.core.model.DiscoverSortOption
import com.globeiptv.core.model.DiscoverTypeFilter
import com.globeiptv.core.model.SubscriptionPlan
import com.globeiptv.core.model.SubtitleColorOption
import com.globeiptv.core.model.SubtitleSizeOption
import java.util.Locale

val LocalIsArabic = staticCompositionLocalOf { false }

fun AppLanguage.isArabicEffective(): Boolean = when (this) {
    AppLanguage.ARABIC -> true
    AppLanguage.ENGLISH -> false
    AppLanguage.SYSTEM -> Locale.getDefault().language.equals("ar", ignoreCase = true)
}

@Composable
fun GlobeLocaleProvider(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val isArabic = language.isArabicEffective()
    val layoutDir = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(
        LocalIsArabic provides isArabic,
        LocalLayoutDirection provides layoutDir,
        content = content,
    )
}

@Composable
@ReadOnlyComposable
fun tr(en: String, ar: String): String = if (LocalIsArabic.current) ar else en

fun trLang(isArabic: Boolean, en: String, ar: String): String = if (isArabic) ar else en

fun AppLanguage.localizedLabel(isArabic: Boolean): String = when (this) {
    AppLanguage.SYSTEM -> if (isArabic) "لغة الجهاز (تلقائي)" else "System Default"
    AppLanguage.ARABIC -> "العربية"
    AppLanguage.ENGLISH -> "English"
}

fun DiscoverTypeFilter.localizedLabel(isArabic: Boolean): String = when (this) {
    DiscoverTypeFilter.ALL -> if (isArabic) "الكل" else "All"
    DiscoverTypeFilter.MOVIES -> if (isArabic) "أفلام" else "Movies"
    DiscoverTypeFilter.SERIES -> if (isArabic) "مسلسلات" else "TV Series"
}

fun DiscoverSortOption.localizedLabel(isArabic: Boolean): String = when (this) {
    DiscoverSortOption.POPULARITY -> if (isArabic) "الأكثر شهرة" else "Popularity"
    DiscoverSortOption.RELEASE_DATE -> if (isArabic) "تاريخ الإصدار" else "Release Date"
    DiscoverSortOption.TOP_RATED -> if (isArabic) "الأعلى تقييماً" else "Top Rated"
}

fun DefaultPlayerOption.localizedLabel(isArabic: Boolean): String = when (this) {
    DefaultPlayerOption.INTERNAL_EXOPLAYER -> if (isArabic) "المشغل الداخلي (ExoPlayer)" else "Internal ExoPlayer"
    DefaultPlayerOption.EXTERNAL_PLAYER -> if (isArabic) "مشغل خارجي (VLC / MX)" else "External Player (VLC / MX)"
}

fun SubtitleSizeOption.localizedLabel(isArabic: Boolean): String = when (this) {
    SubtitleSizeOption.SMALL -> if (isArabic) "صغير" else "Small"
    SubtitleSizeOption.MEDIUM -> if (isArabic) "متوسط" else "Medium"
    SubtitleSizeOption.LARGE -> if (isArabic) "كبير" else "Large"
    SubtitleSizeOption.EXTRA_LARGE -> if (isArabic) "كبير جداً" else "Extra Large"
}

fun SubtitleColorOption.localizedLabel(isArabic: Boolean): String = when (this) {
    SubtitleColorOption.WHITE -> if (isArabic) "أبيض" else "White"
    SubtitleColorOption.YELLOW -> if (isArabic) "أصفر" else "Yellow"
    SubtitleColorOption.CYAN -> if (isArabic) "سماوي" else "Cyan"
}

fun SubscriptionPlan.localizedLabel(isArabic: Boolean): String = when (this) {
    SubscriptionPlan.GUEST -> if (isArabic) "زائر (عرض البوسترات فقط)" else "Guest (Posters Only)"
    SubscriptionPlan.FREE -> if (isArabic) "مجاني" else "Free"
    SubscriptionPlan.PRO -> if (isArabic) "احترافي (Pro)" else "Pro"
    SubscriptionPlan.ULTRA -> if (isArabic) "ألترا (Ultra)" else "Ultra"
}

fun translateAspectMode(mode: Int, isArabic: Boolean): String = when (mode) {
    1 -> if (isArabic) "ملء الشاشة" else "Fill"
    2 -> if (isArabic) "تكبير" else "Zoom"
    else -> if (isArabic) "ملائمة" else "Fit"
}

fun translateSubtitleLanguage(lang: String, isArabic: Boolean): String {
    if (!isArabic) return lang
    return when (lang.trim().lowercase(Locale.US)) {
        "arabic", "ar", "ara" -> "العربية"
        "english", "en", "eng" -> "الإنجليزية"
        "french", "fr", "fre" -> "الفرنسية"
        "spanish", "es", "spa" -> "الإسبانية"
        "german", "de" -> "الألمانية"
        "turkish", "tr" -> "التركية"
        "auto", "system" -> "تلقائي"
        "off", "none" -> "إيقاف"
        else -> lang
    }
}

fun translateGenre(genre: String, isArabic: Boolean): String {
    if (!isArabic) return genre
    return when (genre.trim().lowercase(Locale.US)) {
        "all" -> "الكل"
        "action" -> "أكشن"
        "adventure" -> "مغامرة"
        "animation" -> "أنيميشن"
        "comedy" -> "كوميديا"
        "crime" -> "جريمة"
        "documentary" -> "وثائقي"
        "drama" -> "دراما"
        "family" -> "عائلي"
        "fantasy" -> "فانتازيا"
        "history" -> "تاريخي"
        "horror" -> "رعب"
        "music" -> "موسيقى"
        "mystery" -> "غموض"
        "romance" -> "رومانسي"
        "science fiction", "sci-fi", "sci-fi & fantasy" -> "خيال علمي"
        "thriller" -> "إثارة"
        "war", "war & politics" -> "حرب"
        "western" -> "غربي"
        "action & adventure" -> "أكشن ومغامرة"
        "kids" -> "أطفال"
        "news" -> "أخبار"
        "reality" -> "واقعي"
        "soap" -> "دراما اجتماعية"
        "talk" -> "حواري"
        "tv movie" -> "فيلم تلفزيوني"
        else -> genre
    }
}

fun translateUiStatus(message: String, isArabic: Boolean): String {
    if (!isArabic || message.isBlank()) return message
    return when (message.trim()) {
        "Language saved" -> "تم حفظ اللغة"
        "Signed out" -> "تم تسجيل الخروج"
        "PIN saved" -> "تم حفظ الرمز السري"
        "PIN updated" -> "تم تحديث الرمز السري"
        "PIN cleared" -> "تم إلغاء الرمز السري"
        "Incorrect PIN" -> "الرمز السري غير صحيح"
        "PIN must be 4 digits" -> "يجب أن يتكون الرمز السري من 4 أرقام"
        "Cloud sync complete" -> "اكتملت المزامنة السحابية"
        "Cloud sync failed" -> "فشلت المزامنة السحابية"
        "Trakt synced" -> "تمت مزامنة Trakt"
        "Trakt disconnected" -> "تم فصل حساب Trakt"
        "Already on the latest version" -> "أنت تستخدم أحدث إصدار بالفعل"
        "Update available" -> "يتوفر تحديث جديد"
        "Download started" -> "بدأ التحميل"
        "Download complete" -> "اكتمل التحميل"
        "Added to Favorites" -> "تمت الإضافة إلى المفضلة"
        "Removed from Favorites" -> "تمت الإزالة من المفضلة"
        "Marked as watched" -> "تم التحديد كمشاهَد"
        "Removed from watched" -> "تمت الإزالة من المشاهَد"
        else -> message
    }
}
