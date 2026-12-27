package com.globeiptv.tv

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import com.globeiptv.core.player.StreamFailoverQueue
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocalMovies
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonPin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.PlayerView
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.size.Precision
import com.globeiptv.core.database.FavoriteItemEntity
import com.globeiptv.core.database.MediaEntryEntity
import com.globeiptv.core.designsystem.GlobeColors
import com.globeiptv.core.designsystem.GlobeMetrics
import com.globeiptv.core.designsystem.GlobeLocaleProvider
import com.globeiptv.core.designsystem.LocalIsArabic
import com.globeiptv.core.designsystem.LtrTemporalBox
import com.globeiptv.core.designsystem.localizedLabel
import com.globeiptv.core.designsystem.tr
import com.globeiptv.core.designsystem.trLang
import com.globeiptv.core.designsystem.translateGenre
import com.globeiptv.core.designsystem.translateSubtitleLanguage
import com.globeiptv.core.designsystem.translateUiStatus
import com.globeiptv.core.designsystem.StreamingServiceLogo
import com.globeiptv.core.model.AppLanguage
import com.globeiptv.core.model.CastMember
import com.globeiptv.core.model.CategorySubFilter
import com.globeiptv.core.model.ContentType
import com.globeiptv.core.model.DiscoverSortOption
import com.globeiptv.core.model.DiscoverTypeFilter
import com.globeiptv.core.model.DiscoveryItem
import com.globeiptv.core.model.StreamingService
import com.globeiptv.core.model.SubtitleColorOption
import com.globeiptv.core.model.SubtitleSizeOption
import com.globeiptv.core.pairing.CastPlayRequest
import com.globeiptv.core.pairing.GlobeCastReceiver
import com.globeiptv.core.pairing.QrCodeGenerator
import javax.inject.Inject
import kotlinx.coroutines.delay
import com.globeiptv.core.updater.AppPlatform
import com.globeiptv.core.updater.UpdateState
import com.globeiptv.feature.catalog.DetailViewModel
import com.globeiptv.feature.catalog.DiscoverViewModel
import com.globeiptv.feature.catalog.FavoritesViewModel
import com.globeiptv.feature.catalog.HomeTab
import com.globeiptv.feature.catalog.HomeViewModel
import com.globeiptv.feature.catalog.SearchViewModel
import com.globeiptv.feature.player.PlayerViewModel
import com.globeiptv.feature.playlists.PlaylistsViewModel
import com.globeiptv.feature.settings.AdultPinViewModel
import com.globeiptv.core.scraper.ProviderHealthStatus
import com.globeiptv.core.scraper.ScraperRepository
import com.globeiptv.feature.settings.SettingsViewModel
import com.globeiptv.feature.settings.UpdateViewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class GlobeTvApp : Application(), SingletonImageLoader.Factory {
    @Inject
    lateinit var scraperRepository: ScraperRepository

    @Inject
    lateinit var cloudSyncManager: com.globeiptv.feature.settings.CloudSyncManager

    @Inject
    lateinit var traktSyncManager: com.globeiptv.feature.settings.TraktSyncManager

    @Inject
    lateinit var castReceiver: GlobeCastReceiver

    @Inject
    lateinit var okHttpClient: okhttp3.OkHttpClient

    @Inject
    lateinit var appUpdateManager: com.globeiptv.core.updater.AppUpdateManager

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun attachBaseContext(base: android.content.Context) {
        // Cap Dispatchers.IO BEFORE any coroutine starts to prevent pthread_create (1040KB stack)
        // thread exhaustion on 32-bit Android 8.0 (armeabi-v7a) TV boxes.
        System.setProperty("kotlinx.coroutines.io.parallelism", "10")
        super.attachBaseContext(base)
    }

    override fun onCreate() {
        super.onCreate()
        com.globeiptv.core.player.GlobeDiagnostics.installCrashHandler(this)
        castReceiver.debugSnapshotProvider = {
            com.globeiptv.core.player.GlobeDiagnostics.buildDebugJson(this)
        }
        castReceiver.lanUpdateHandler = { apkUrl, expectedSha ->
            appScope.launch {
                val updatesDir = java.io.File(cacheDir, "updates").apply { mkdirs() }
                val targetFile = java.io.File(updatesDir, "globe_lan_update.apk")
                if (targetFile.exists()) targetFile.delete()
                com.globeiptv.core.player.GlobeDiagnostics.log("LAN_UPDATE", "Downloading $apkUrl")
                runCatching {
                    val req = okhttp3.Request.Builder().url(apkUrl).get().build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val body = resp.body ?: error("Empty body")
                        val digest = java.security.MessageDigest.getInstance("SHA-256")
                        body.byteStream().use { input ->
                            targetFile.outputStream().use { output ->
                                val buf = ByteArray(16 * 1024)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n == -1) break
                                    output.write(buf, 0, n)
                                    digest.update(buf, 0, n)
                                }
                            }
                        }
                        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                        if (!expectedSha.isNullOrBlank() && !actualSha.equals(expectedSha, ignoreCase = true)) {
                            targetFile.delete()
                            error("SHA-256 mismatch")
                        }
                        com.globeiptv.core.player.GlobeDiagnostics.log("LAN_UPDATE", "Downloaded ${targetFile.length()} bytes -> launching installer")
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            appUpdateManager.launchInstaller(targetFile)
                        }
                    }
                }.onFailure { err ->
                    com.globeiptv.core.player.GlobeDiagnostics.log("LAN_UPDATE", "Failed: ${err.message}")
                }
            }
            "Download started"
        }
        // Defer background network/provider sync & cast service slightly on cold start
        // so the TV splash animation and first frame get uninterrupted Main-Thread & I/O priority.
        appScope.launch {
            delay(2_200L)
            GlobeCastService.start(this@GlobeTvApp)
            scraperRepository.autoSyncProvidersIfNeeded()
            cloudSyncManager.pullInBackground {
                traktSyncManager.syncInBackgroundIfConnected()
            }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
            }
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.16)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("globe_tv_img_cache"))
                    .maxSizeBytes(96L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
private val GlobeTvColorScheme = darkColorScheme(
    primary = GlobeColors.ElectricCyan,
    onPrimary = GlobeColors.OnPrimary,
    primaryContainer = GlobeColors.PrimaryContainer,
    onPrimaryContainer = GlobeColors.OnPrimaryContainer,
    secondary = GlobeColors.Secondary,
    background = GlobeColors.NearBlack,
    surface = GlobeColors.Surface,
    onSurface = GlobeColors.OnSurface,
    onSurfaceVariant = GlobeColors.OnSurfaceVariant,
    border = GlobeColors.OutlineVariant,
    error = GlobeColors.Error,
)

@AndroidEntryPoint
class TvMainActivity : ComponentActivity() {
    @Inject
    lateinit var castReceiver: GlobeCastReceiver

    @Inject
    lateinit var appSettingsRepository: com.globeiptv.feature.settings.AppSettingsRepository

    @OptIn(ExperimentalTvMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        GlobeCastService.start(this)
        GlobeCastService.dismissIncomingNotification(this)
        castReceiver.start()
        val launchedFromCast = intent?.getBooleanExtra(GlobeCastService.EXTRA_FROM_CAST, false) == true ||
            castReceiver.pendingCast.value != null
        setContent {
            val appSettings by appSettingsRepository.settings.collectAsStateWithLifecycle()
            GlobeLocaleProvider(language = appSettings.language) {
                MaterialTheme(colorScheme = GlobeTvColorScheme) {
                    var showSplash by androidx.compose.runtime.saveable.rememberSaveable {
                        mutableStateOf(!launchedFromCast)
                    }
                    // Mount Splash ALONE first so NavHost/ViewModels/Room/Coil don't contend with
                    // the 60fps logo animation on low-end Android TV SoCs.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(GlobeColors.NearBlack),
                    ) {
                        if (showSplash) {
                            GlobeTvSplashOverlay(onFinished = { showSplash = false })
                        } else {
                            GlobeTvRoot(castReceiver = castReceiver)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        GlobeCastService.dismissIncomingNotification(this)
    }

    override fun onResume() {
        super.onResume()
        GlobeCastService.dismissIncomingNotification(this)
    }
}

@Composable
private fun GlobeTvSplashOverlay(onFinished: () -> Unit) {
    val context = LocalContext.current
    var started by remember { mutableStateOf(false) }
    var textVisible by remember { mutableStateOf(false) }
    var fadingOut by remember { mutableStateOf(false) }
    var mediaPlayerRef by remember { mutableStateOf<android.media.MediaPlayer?>(null) }

    // Load & play chime off the Main Thread so frame #1 never stalls on Android TV
    LaunchedEffect(Unit) {
        val mp = kotlinx.coroutines.withContext(Dispatchers.IO) {
            runCatching {
                android.media.MediaPlayer.create(context, R.raw.globe_splash_chime)?.apply {
                    setVolume(0.45f, 0.45f)
                    setOnCompletionListener { runCatching { it.release() } }
                }
            }.getOrNull()
        }
        mediaPlayerRef = mp
        runCatching { mp?.start() }
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                if (mediaPlayerRef?.isPlaying == true) mediaPlayerRef?.stop()
                mediaPlayerRef?.release()
                mediaPlayerRef = null
            }
        }
    }

    val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "tvSplashOrbit")
    val orbitAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(durationMillis = 2200, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "tvOrbitAngle",
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.06f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(durationMillis = 950),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "tvGlowPulse",
    )
    val logoScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (started) 1f else 0.65f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessLow,
        ),
        label = "tvSplashScale",
    )
    val titleAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (textVisible) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 550),
        label = "tvSplashTitleAlpha",
    )
    val titleOffsetY by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (textVisible) 0f else 32f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 550),
        label = "tvSplashTitleOffset",
    )
    val barProgress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 1500),
        label = "tvSplashBar",
    )
    val overlayAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (fadingOut) 0f else 1f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 360),
        label = "tvSplashOverlayAlpha",
    )

    // Pre-allocate brushes once instead of rebuilding GPU shaders on every animation frame
    val glowBrush = remember {
        Brush.radialGradient(
            colors = listOf(
                GlobeColors.ElectricCyan.copy(alpha = 0.28f),
                GlobeColors.ElectricCyan.copy(alpha = 0.06f),
                Color.Transparent,
            ),
        )
    }
    val orbitBrush = remember {
        Brush.sweepGradient(
            colors = listOf(Color.Transparent, GlobeColors.ElectricCyan, Color.White, Color.Transparent),
        )
    }
    val barBrush = remember {
        Brush.horizontalGradient(
            listOf(GlobeColors.ElectricCyan.copy(alpha = 0.5f), GlobeColors.ElectricCyan, Color.White),
        )
    }

    LaunchedEffect(Unit) {
        started = true
        delay(280L)
        textVisible = true
        delay(1300L)
        fadingOut = true
        delay(380L)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha }
            .background(Color(0xFF0B1013)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Box(
                modifier = Modifier.size(252.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Static radial glow scaled purely on GPU
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = glowPulse
                            scaleY = glowPulse
                        }
                        .background(glowBrush, shape = CircleShape),
                )
                // Static arc ring rotated purely on GPU via graphicsLayer (zero per-frame shader allocations)
                androidx.compose.foundation.Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = orbitAngle },
                ) {
                    val strokeW = 4.dp.toPx()
                    val inset = 10.dp.toPx()
                    val arcSize = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
                    val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                    drawArc(
                        brush = orbitBrush,
                        startAngle = 0f,
                        sweepAngle = 115f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = strokeW,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        ),
                    )
                    drawArc(
                        color = GlobeColors.ElectricCyan.copy(alpha = 0.45f),
                        startAngle = 180f,
                        sweepAngle = 75f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 2.5.dp.toPx(),
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        ),
                    )
                }
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(id = R.drawable.globe_splash_logo),
                    contentDescription = "Globe IPTV",
                    modifier = Modifier
                        .size(192.dp)
                        .graphicsLayer {
                            scaleX = logoScale
                            scaleY = logoScale
                        }
                        .clip(RoundedCornerShape(44.dp)),
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.graphicsLayer {
                    alpha = titleAlpha
                    translationY = titleOffsetY
                },
            ) {
                Text(
                    text = "GLOBE IPTV",
                    color = Color.White,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 5.sp,
                )
                Text(
                    text = tr("LIVE TV  •  MOVIES  •  SERIES", "بث مباشر  •  أفلام  •  مسلسلات"),
                    color = GlobeColors.ElectricCyan,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.8.sp,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .width(200.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.12f)),
            ) {
                // GPU-only scaleX avoids full Compose measure/layout every frame
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .graphicsLayer {
                            scaleX = barProgress
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        }
                        .clip(RoundedCornerShape(4.dp))
                        .background(barBrush),
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GlobeTvRoot(
    castReceiver: GlobeCastReceiver,
    homeViewModel: HomeViewModel = hiltViewModel(),
    updateViewModel: UpdateViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: "home"
    val showRail = currentRoute in setOf("home", "discover", "favorites", "search", "playlists", "settings")
    val selectedHomeTab by homeViewModel.selectedTab.collectAsStateWithLifecycle()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    val appSettings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val authUiState by settingsViewModel.authUiState.collectAsStateWithLifecycle()
    var activeCastRequest by remember { mutableStateOf<CastPlayRequest?>(null) }
    var showTvAuthGate by remember { mutableStateOf(false) }
    var pendingTvPlayerRoute by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        updateViewModel.checkForUpdate(AppPlatform.TV, silentOnError = true)
        settingsViewModel.refreshOnlineSession()
    }

    LaunchedEffect(appSettings.isSignedIn, appSettings.hasSeenAuthGate) {
        if (!appSettings.isSignedIn && !appSettings.hasSeenAuthGate) {
            showTvAuthGate = true
        } else if (appSettings.isSignedIn) {
            showTvAuthGate = false
            pendingTvPlayerRoute?.let { r ->
                pendingTvPlayerRoute = null
                navController.navigate(r)
            }
        }
    }

    fun guardedTvPlayer(route: String) {
        if (appSettings.canWatchStreams) {
            navController.navigate(route)
        } else {
            pendingTvPlayerRoute = route
            showTvAuthGate = true
        }
    }

    LaunchedEffect(castReceiver) {
        castReceiver.consumePendingCast()?.let { pending ->
            if (appSettings.canWatchStreams && (!pending.isLive || appSettings.canUseLiveTv)) {
                activeCastRequest = pending
                navController.navigate("player_cast") {
                    launchSingleTop = true
                }
            } else {
                showTvAuthGate = true
            }
        }
        castReceiver.incomingCast.collect { req ->
            castReceiver.consumePendingCast()
            if (appSettings.canWatchStreams && (!req.isLive || appSettings.canUseLiveTv)) {
                activeCastRequest = req
                navController.navigate("player_cast") {
                    launchSingleTop = true
                }
            } else {
                showTvAuthGate = true
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack),
    ) {
        if (showRail) {
            TvNavRail(
                currentRoute = currentRoute,
                selectedHomeTab = selectedHomeTab,
                onSelectCategory = { tab ->
                    homeViewModel.selectTab(tab)
                    if (currentRoute != "home") {
                        navController.navigate("home") {
                            launchSingleTop = true
                            popUpTo("home") { inclusive = false }
                        }
                    }
                },
                onSelectRoute = { route ->
                    navController.navigate(route) {
                        launchSingleTop = true
                        popUpTo("home") { saveState = true }
                        restoreState = true
                    }
                },
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            NavHost(navController = navController, startDestination = "home") {
                composable("home") {
                    TvHomeScreen(
                        viewModel = homeViewModel,
                        updateState = updateState,
                        onDownloadUpdate = updateViewModel::startDownload,
                        onInstallUpdate = updateViewModel::installDownloadedApk,
                        onOpenDetail = { id -> navController.navigate("detail/$id") },
                        onOpenDiscoveryDetail = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
                        onOpenPlayer = { id -> guardedTvPlayer("player/$id") },
                        onOpenPlaylists = { navController.navigate("playlists") },
                    )
                }
                composable("discover") {
                    TvDiscoverScreen(
                        onOpenDiscoveryDetail = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
                    )
                }
                composable("favorites") {
                    TvFavoritesScreen(
                        onOpenEntry = { id -> navController.navigate("detail/$id") },
                        onOpenDiscovery = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
                    )
                }
                composable("search") {
                    TvSearchScreen(
                        onOpenDetail = { id -> navController.navigate("detail/$id") },
                        onOpenDiscoveryDetail = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
                    )
                }
                composable("playlists") {
                    TvPlaylistsAndQrScreen()
                }
                composable("account") {
                    TvAccountScreen()
                }
                composable("settings") {
                    TvSettingsScreen(
                        updateViewModel = updateViewModel,
                        castIpAddress = castReceiver.getLocalIpAddress(),
                        onOpenPlaylists = { navController.navigate("playlists") },
                    )
                }
                composable(
                    route = "detail/{entryId}",
                    arguments = listOf(navArgument("entryId") { type = NavType.LongType }),
                ) { entry ->
                    val id = entry.arguments?.getLong("entryId") ?: return@composable
                    TvDetailScreen(
                        entryId = id,
                        discoveryId = null,
                        isAdminSignedIn = appSettings.isAdminSignedIn,
                        canWatchStreams = appSettings.canWatchStreams,
                        onRequireAuth = { showTvAuthGate = true },
                        onPlayEntry = { playId -> guardedTvPlayer("player/$playId") },
                        onPlayDirectUrl = { title, url ->
                            guardedTvPlayer("player_url?title=${Uri.encode(title)}&url=${Uri.encode(url)}")
                        },
                        onPlayTrailer = { ytId, title ->
                            navController.navigate("trailer?ytId=${Uri.encode(ytId.orEmpty())}&title=${Uri.encode(title)}")
                        },
                        onOpenDiscoveryDetail = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
                        onOpenSettings = { navController.navigate("settings") },
                    )
                }
                composable(
                    route = "discover_detail/{discoveryId}",
                    arguments = listOf(navArgument("discoveryId") { type = NavType.StringType }),
                ) { entry ->
                    val discId = entry.arguments?.getString("discoveryId") ?: return@composable
                    TvDetailScreen(
                        entryId = null,
                        discoveryId = discId,
                        isAdminSignedIn = appSettings.isAdminSignedIn,
                        canWatchStreams = appSettings.canWatchStreams,
                        onRequireAuth = { showTvAuthGate = true },
                        onPlayEntry = { playId -> guardedTvPlayer("player/$playId") },
                        onPlayDirectUrl = { title, url ->
                            guardedTvPlayer("player_url?title=${Uri.encode(title)}&url=${Uri.encode(url)}")
                        },
                        onPlayTrailer = { ytId, title ->
                            navController.navigate("trailer?ytId=${Uri.encode(ytId.orEmpty())}&title=${Uri.encode(title)}")
                        },
                        onOpenDiscoveryDetail = { nextDiscId -> navController.navigate("discover_detail/${Uri.encode(nextDiscId)}") },
                        onOpenSettings = { navController.navigate("settings") },
                    )
                }
                composable(
                    route = "trailer?ytId={ytId}&title={title}",
                    arguments = listOf(
                        navArgument("ytId") { type = NavType.StringType; defaultValue = "" },
                        navArgument("title") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { entry ->
                    val ytId = entry.arguments?.getString("ytId").orEmpty()
                    val title = entry.arguments?.getString("title").orEmpty()
                    TvTrailerScreen(
                        youtubeId = ytId,
                        title = title,
                        onClose = { navController.popBackStack() },
                    )
                }
                composable(
                    route = "player/{entryId}",
                    arguments = listOf(navArgument("entryId") { type = NavType.LongType }),
                ) { entry ->
                    val id = entry.arguments?.getLong("entryId") ?: return@composable
                    TvPlayerScreen(entryId = id, directTitle = null, directUrl = null, castReceiver = castReceiver, onBack = { navController.popBackStack() })
                }
                composable(
                    route = "player_url?title={title}&url={url}",
                    arguments = listOf(
                        navArgument("title") { type = NavType.StringType; defaultValue = "" },
                        navArgument("url") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { entry ->
                    val title = entry.arguments?.getString("title").orEmpty()
                    val url = entry.arguments?.getString("url").orEmpty()
                    TvPlayerScreen(entryId = null, directTitle = title, directUrl = url, castReceiver = castReceiver, onBack = { navController.popBackStack() })
                }
                composable("player_cast") {
                    TvPlayerScreen(
                        entryId = null,
                        directTitle = null,
                        directUrl = null,
                        castRequest = activeCastRequest,
                        castReceiver = castReceiver,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
    }

    if (showTvAuthGate && !appSettings.isSignedIn) {
        val signInFocusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(80L)
            runCatching { signInFocusRequester.requestFocus() }
        }
        BackHandler {
            settingsViewModel.markAuthGateSeen()
            pendingTvPlayerRoute = null
            showTvAuthGate = false
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.88f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(540.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(GlobeColors.SurfaceContainer)
                    .padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    tr("Sign In Required to Watch", "يجب تسجيل الدخول للمشاهدة"),
                    color = GlobeColors.ElectricCyan,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                )
                Text(
                    tr("Sign in or create a free account (2 providers) from the Account menu to watch streams. Guests can browse posters only.", "سجّل الدخول أو أنشئ حساباً مجانياً (مزوّدان) من قائمة الحساب للمشاهدة. يمكن للزوار تصفح البوسترات فقط."),
                    color = GlobeColors.OnSurfaceVariant,
                    fontSize = 15.sp,
                )
                authUiState.error?.let { err ->
                    Text(err, color = GlobeColors.Error, fontSize = 13.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            settingsViewModel.markAuthGateSeen()
                            pendingTvPlayerRoute = null
                            showTvAuthGate = false
                            navController.navigate("account") { launchSingleTop = true }
                        },
                        modifier = Modifier.focusRequester(signInFocusRequester),
                        colors = ButtonDefaults.colors(
                            containerColor = GlobeColors.ElectricCyan,
                            contentColor = GlobeColors.OnPrimary,
                        ),
                    ) {
                        Text(tr("Open Account / Sign In", "فتح الحساب / تسجيل الدخول"), fontWeight = FontWeight.Black)
                    }
                    Button(
                        onClick = {
                            settingsViewModel.markAuthGateSeen()
                            pendingTvPlayerRoute = null
                            showTvAuthGate = false
                        },
                    ) {
                        Text(tr("Browse Posters Only", "تصفح البوسترات فقط"))
                    }
                }
            }
        }
    }
    }
}

private data class TvNavItem(
    val key: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    val badgeText: String? = null,
    val badgeAccent: Color = GlobeColors.ElectricCyan,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvNavRail(
    currentRoute: String,
    selectedHomeTab: HomeTab,
    onSelectCategory: (HomeTab) -> Unit,
    onSelectRoute: (String) -> Unit,
) {
    var railFocused by remember { mutableStateOf(false) }
    val railWidth by animateDpAsState(
        targetValue = if (railFocused) 212.dp else 76.dp,
        animationSpec = tween(durationMillis = 180),
        label = "tvRailWidth",
    )

    val categoryItems = listOf(
        HomeTab.ALL to TvNavItem("ALL", tr("Home", "الرئيسية"), icon = Icons.Rounded.SpaceDashboard),
        HomeTab.MOVIES to TvNavItem("MOVIES", tr("Movies", "أفلام"), icon = Icons.Rounded.LocalMovies),
        HomeTab.TV_SERIES to TvNavItem("TV_SERIES", tr("TV Series", "مسلسلات"), icon = Icons.Rounded.VideoLibrary),
        HomeTab.ARABIC to TvNavItem("ARABIC", tr("Arabic", "محتوى عربي"), badgeText = "ع", badgeAccent = Color(0xFF00E676)),
        HomeTab.TURKISH to TvNavItem("TURKISH", tr("Turkish", "تركي"), badgeText = "☪", badgeAccent = Color(0xFFFF5252)),
        HomeTab.INDIAN to TvNavItem("INDIAN", tr("Indian", "هندي"), badgeText = "IN", badgeAccent = Color(0xFFFFAB40)),
        HomeTab.KOREAN_DRAMA to TvNavItem("KOREAN_DRAMA", tr("K-Drama", "دراما كورية"), badgeText = "☯", badgeAccent = Color(0xFF40C4FF)),
        HomeTab.KIDS_ANIMATION to TvNavItem("KIDS_ANIMATION", tr("Kids", "أطفال وأنيميشن"), icon = Icons.Rounded.AutoAwesome),
        HomeTab.CALENDAR to TvNavItem("CALENDAR", tr("Calendar", "جدول الحلقات"), badgeText = "📅", badgeAccent = GlobeColors.ElectricCyan),
        HomeTab.TRAKT_LISTS to TvNavItem("TRAKT_LISTS", tr("Trakt Lists", "قوائم Trakt"), badgeText = "📋", badgeAccent = Color(0xFFED1C24)),
        HomeTab.LIVE_TV to TvNavItem("LIVE_TV", tr("Live TV", "بث مباشر"), icon = Icons.Rounded.Sensors),
    )
    val utilityItems = listOf(
        TvNavItem("discover", tr("Discover", "استكشف"), icon = Icons.Rounded.TravelExplore),
        TvNavItem("favorites", tr("Favorites", "المفضلة"), icon = Icons.Rounded.Bookmark),
        TvNavItem("search", tr("Search", "البحث"), icon = Icons.Rounded.ManageSearch),
        TvNavItem("playlists", tr("Playlists & QR", "الاشتراكات و QR"), icon = Icons.Rounded.Subscriptions),
        TvNavItem("account", tr("Account", "الحساب"), icon = Icons.Rounded.PersonPin),
        TvNavItem("settings", tr("Settings", "الإعدادات"), icon = Icons.Rounded.Tune),
    )

    LazyColumn(
        modifier = Modifier
            .width(railWidth)
            .fillMaxHeight()
            .background(GlobeColors.SurfaceContainerLow)
            .onFocusChanged { railFocused = it.hasFocus }
            .padding(horizontal = 12.dp, vertical = 18.dp),
        horizontalAlignment = if (railFocused) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "G",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = GlobeColors.ElectricCyan,
                )
                if (railFocused) {
                    Text(
                        text = "Globe IPTV",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        color = GlobeColors.OnSurface,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        items(categoryItems, key = { it.first.name }) { (tab, item) ->
            val selected = currentRoute == "home" && selectedHomeTab == tab
            TvNavRailRowButton(
                item = item,
                selected = selected,
                expanded = railFocused,
                onClick = { onSelectCategory(tab) },
            )
        }
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .height(1.dp)
                    .background(GlobeColors.SurfaceContainerHigh),
            )
        }
        items(utilityItems, key = { it.key }) { item ->
            val selected = currentRoute == item.key
            TvNavRailRowButton(
                item = item,
                selected = selected,
                expanded = railFocused,
                onClick = { onSelectRoute(item.key) },
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvNavRailRowButton(
    item: TvNavItem,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bgColor = when {
        focused -> GlobeColors.ElectricCyan
        selected -> GlobeColors.PrimaryContainer
        else -> GlobeColors.SurfaceContainer
    }
    val fgColor = when {
        focused -> GlobeColors.OnPrimary
        selected -> GlobeColors.ElectricCyan
        else -> GlobeColors.OnSurfaceVariant
    }
    Button(
        onClick = onClick,
        colors = ButtonDefaults.colors(
            containerColor = bgColor,
            contentColor = fgColor,
            focusedContainerColor = GlobeColors.ElectricCyan,
            focusedContentColor = GlobeColors.OnPrimary,
        ),
        modifier = Modifier
            .then(if (expanded) Modifier.fillMaxWidth() else Modifier.size(48.dp))
            .height(46.dp)
            .onFocusChanged { focused = it.isFocused },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (expanded) Arrangement.spacedBy(12.dp) else Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (item.badgeText != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(21.dp),
                ) {
                    Text(
                        text = item.badgeText,
                        fontSize = if (item.badgeText.length == 1) 17.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = fgColor,
                        maxLines = 1,
                    )
                }
            } else if (item.icon != null) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    modifier = Modifier.size(21.dp),
                )
            }
            if (expanded) {
                Text(
                    text = item.label,
                    fontSize = 14.sp,
                    fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvHomeScreen(
    viewModel: HomeViewModel,
    updateState: UpdateState,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    onOpenDiscoveryDetail: (String) -> Unit,
    onOpenPlayer: (Long) -> Unit,
    onOpenPlaylists: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingRemoveCw by remember { mutableStateOf<com.globeiptv.core.database.ContinueWatchingEntity?>(null) }
    val tabs = listOf(
        HomeTab.ALL to tr("All", "الكل"),
        HomeTab.MOVIES to tr("Movies", "أفلام"),
        HomeTab.TV_SERIES to tr("TV Series", "مسلسلات"),
        HomeTab.ARABIC to tr("Arabic", "محتوى عربي"),
        HomeTab.KOREAN_DRAMA to tr("K-Drama", "دراما كورية"),
        HomeTab.INDIAN to tr("Indian", "هندي"),
        HomeTab.TURKISH to tr("Turkish", "تركي"),
        HomeTab.KIDS_ANIMATION to tr("Kids", "أطفال وأنيميشن"),
    )
    val serviceRows = remember(state.serviceItems) { state.serviceItems.chunked(5) }
    val activeTabItems = if (state.selectedSubFilter != CategorySubFilter.ALL) {
        state.subFilterItems
    } else {
        when (state.selectedTab) {
            HomeTab.MOVIES -> state.discovery.movies
            HomeTab.TV_SERIES -> state.discovery.series
            HomeTab.ARABIC -> state.discovery.arabic
            HomeTab.KOREAN_DRAMA -> state.discovery.koreanDrama
            HomeTab.INDIAN -> state.discovery.indian
            HomeTab.TURKISH -> state.discovery.turkish
            HomeTab.KIDS_ANIMATION -> state.discovery.kidsAnimation
            else -> emptyList()
        }
    }
    val activeTabRows = remember(activeTabItems) { activeTabItems.chunked(5) }

    Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = GlobeMetrics.TvOverscanPadding,
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // Update Available Banner (10-foot D-Pad focusable)
        if (updateState is UpdateState.UpdateAvailable || updateState is UpdateState.Downloading || updateState is UpdateState.ReadyToInstall) {
            item(key = "tv_update_banner", contentType = "banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF231F0E))
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = when (updateState) {
                                is UpdateState.UpdateAvailable -> tr("Update Available: v${updateState.manifest.versionName}", "يتوفر تحديث: v${updateState.manifest.versionName}")
                                is UpdateState.Downloading -> tr("Downloading Update... ${updateState.progressPercent}%", "جارٍ تحميل التحديث... ${updateState.progressPercent}%")
                                is UpdateState.ReadyToInstall -> tr("Update v${updateState.manifest.versionName} Ready to Install", "التحديث v${updateState.manifest.versionName} جاهز للتثبيت")
                                else -> tr("Update", "تحديث")
                            },
                            color = Color(0xFFF5C518),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                        )
                        val notes = when (updateState) {
                            is UpdateState.UpdateAvailable -> updateState.manifest.changelogAr.ifBlank { updateState.manifest.changelogEn }
                            else -> ""
                        }
                        if (notes.isNotBlank()) {
                            Text(notes, color = GlobeColors.OnSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    when (updateState) {
                        is UpdateState.UpdateAvailable -> {
                            Button(
                                onClick = onDownloadUpdate,
                                colors = ButtonDefaults.colors(
                                    containerColor = Color(0xFFF5C518),
                                    contentColor = Color(0xFF0A0A0F),
                                    focusedContainerColor = GlobeColors.ElectricCyan,
                                    focusedContentColor = GlobeColors.OnPrimary,
                                ),
                            ) {
                                Text(tr("Update Now", "تحديث الآن"), fontWeight = FontWeight.Black)
                            }
                        }
                        is UpdateState.ReadyToInstall -> {
                            Button(
                                onClick = onInstallUpdate,
                                colors = ButtonDefaults.colors(
                                    containerColor = GlobeColors.ElectricCyan,
                                    contentColor = GlobeColors.OnPrimary,
                                ),
                            ) {
                                Text(tr("Install Now", "تثبيت الآن"), fontWeight = FontWeight.Black)
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }

        // 10-foot Focusable Category Tabs
        item(key = "tv_tabs_row", contentType = "tabs") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(tabs, key = { it.first.name }) { (tab, label) ->
                    val selected = state.selectedTab == tab
                    Button(
                        onClick = { viewModel.selectTab(tab) },
                        colors = ButtonDefaults.colors(
                            containerColor = if (selected) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainer,
                            contentColor = if (selected) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                            focusedContainerColor = GlobeColors.ElectricCyan,
                            focusedContentColor = GlobeColors.OnPrimary,
                        ),
                    ) {
                        Text(label, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (state.discovery.isLoading && state.discovery.movies.isEmpty() && state.discovery.series.isEmpty()) {
            item(key = "tv_loading_banner", contentType = "banner") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(GlobeColors.SurfaceContainer)
                        .padding(32.dp),
                ) {
                    Text(
                        tr("Loading Movies, TV Series, Korean Drama & Kids...", "جارٍ تحميل الأفلام والمسلسلات والدراما الكورية والأطفال..."),
                        color = GlobeColors.ElectricCyan,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Popular Services Row (10-foot D-Pad focusable)
        if (state.selectedTab == HomeTab.ALL) {
            item(key = "tv_popular_services", contentType = "services") {
                TvPopularServicesRow(
                    selectedService = state.selectedService,
                    onSelectService = viewModel::selectService,
                )
            }
        }

        if (state.selectedService != null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = tr("${state.selectedService!!.displayName} Catalog", "كتالوج ${state.selectedService!!.displayName}"),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        color = GlobeColors.ElectricCyan,
                    )
                    Button(onClick = { viewModel.selectService(null) }) {
                        Text(tr("Clear Filter", "إزالة الفلتر"))
                    }
                }
            }
            if (state.isLoadingService) {
                item { Text(tr("Loading ${state.selectedService!!.displayName}...", "جارٍ تحميل ${state.selectedService!!.displayName}..."), color = GlobeColors.ElectricCyan) }
            } else {
                itemsIndexed(
                    serviceRows,
                    key = { idx, row -> "svc_${state.selectedService?.name}_${row.firstOrNull()?.id ?: idx}" },
                ) { _, rowItems ->
                    TvDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                }
            }
        } else when (state.selectedTab) {
            HomeTab.ALL -> {
                val featured = state.discovery.movies.firstOrNull() ?: state.discovery.series.firstOrNull()
                if (featured != null) {
                    item(key = "tv_hero_banner", contentType = "hero") {
                        TvFeaturedHeroBanner(
                            item = featured,
                            playlistsCount = state.playlists.size,
                            onOpenDetails = { onOpenDiscoveryDetail(featured.id) },
                            onOpenPlaylists = onOpenPlaylists,
                        )
                    }
                }
                if (state.continueWatchingItems.isNotEmpty()) {
                    item(key = "tv_continue_watching_row", contentType = "cw_row") {
                        TvContinueWatchingRow(
                            items = state.continueWatchingItems,
                            onClick = { cw ->
                                if (cw.isDiscovery) {
                                    viewModel.ensureContinueWatchingRegistered(cw)?.let(onOpenDiscoveryDetail)
                                } else {
                                    cw.entryId?.let(onOpenPlayer)
                                }
                            },
                            onLongClick = { cw -> pendingRemoveCw = cw },
                        )
                    }
                }
                if (state.watchlistItems.isNotEmpty()) {
                    item(key = "tv_watchlist_row", contentType = "watchlist_row") {
                        TvWatchlistRow(
                            items = state.watchlistItems,
                            onClick = { fav ->
                                if (fav.isDiscovery) {
                                    viewModel.ensureFavoriteRegistered(fav)?.let(onOpenDiscoveryDetail)
                                } else {
                                    fav.entryId?.let(onOpenDetail)
                                }
                            },
                        )
                    }
                }
                if (state.recommendedForYou.isNotEmpty()) {
                    item(key = "tv_trakt_recommended_row", contentType = "discovery_row") {
                        TvDiscoveryRow(
                            title = tr("Recommended For You", "مقترح لك"),
                            itemsList = state.recommendedForYou,
                            onClick = { onOpenDiscoveryDetail(it.id) },
                        )
                    }
                }
                state.pinnedTraktRows.forEach { (listName, listItems) ->
                    item(key = "tv_pinned_trakt_$listName", contentType = "discovery_row") {
                        TvDiscoveryRow(
                            title = "📌 $listName",
                            itemsList = listItems,
                            onClick = { onOpenDiscoveryDetail(it.id) },
                        )
                    }
                }
                if (state.discovery.movies.isNotEmpty()) {
                    item(key = "tv_row_movies", contentType = "discovery_row") { TvDiscoveryRow(tr("Movies", "أفلام"), state.discovery.movies, onClick = { onOpenDiscoveryDetail(it.id) }) }
                }
                if (state.discovery.series.isNotEmpty()) {
                    item(key = "tv_row_series", contentType = "discovery_row") { TvDiscoveryRow(tr("TV Series", "مسلسلات"), state.discovery.series, onClick = { onOpenDiscoveryDetail(it.id) }) }
                }
                if (state.discovery.arabic.isNotEmpty()) {
                    item(key = "tv_row_arabic", contentType = "discovery_row") { TvDiscoveryRow(tr("Arabic", "محتوى عربي"), state.discovery.arabic, onClick = { onOpenDiscoveryDetail(it.id) }) }
                }
                if (state.discovery.koreanDrama.isNotEmpty()) {
                    item(key = "tv_row_kdrama", contentType = "discovery_row") { TvDiscoveryRow(tr("K-Drama", "دراما كورية"), state.discovery.koreanDrama, onClick = { onOpenDiscoveryDetail(it.id) }) }
                }
                if (state.discovery.indian.isNotEmpty()) {
                    item(key = "tv_row_indian", contentType = "discovery_row") { TvDiscoveryRow(tr("Indian", "هندي"), state.discovery.indian, onClick = { onOpenDiscoveryDetail(it.id) }) }
                }
                if (state.discovery.turkish.isNotEmpty()) {
                    item(key = "tv_row_turkish", contentType = "discovery_row") { TvDiscoveryRow(tr("Turkish", "تركي"), state.discovery.turkish, onClick = { onOpenDiscoveryDetail(it.id) }) }
                }
                if (state.discovery.kidsAnimation.isNotEmpty()) {
                    item(key = "tv_row_kids", contentType = "discovery_row") { TvDiscoveryRow(tr("Kids", "أطفال وأنيميشن"), state.discovery.kidsAnimation, onClick = { onOpenDiscoveryDetail(it.id) }) }
                }
                if (state.moviesPreview.isNotEmpty()) {
                    item(key = "tv_row_m3u_movies", contentType = "media_row") { TvMediaRow("My M3U Movies", state.moviesPreview, onClick = { onOpenDetail(it.id) }) }
                }
            }

            HomeTab.MOVIES,
            HomeTab.TV_SERIES,
            HomeTab.ARABIC,
            HomeTab.KOREAN_DRAMA,
            HomeTab.INDIAN,
            HomeTab.TURKISH,
            HomeTab.KIDS_ANIMATION -> {
                if (state.selectedTab == HomeTab.ARABIC ||
                    state.selectedTab == HomeTab.KOREAN_DRAMA ||
                    state.selectedTab == HomeTab.INDIAN ||
                    state.selectedTab == HomeTab.TURKISH ||
                    state.selectedTab == HomeTab.KIDS_ANIMATION
                ) {
                    item {
                        val subOptions = buildList {
                            add(CategorySubFilter.ALL to tr("All", "الكل"))
                            add(CategorySubFilter.MOVIES to tr("Movies", "أفلام"))
                            add(CategorySubFilter.SERIES to tr("TV Series", "مسلسلات"))
                            if (state.selectedTab == HomeTab.ARABIC) {
                                add(CategorySubFilter.PROGRAMS to tr("Programs", "برامج"))
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(subOptions, key = { it.first.name }) { (sub, label) ->
                                val selected = state.selectedSubFilter == sub
                                Button(
                                    onClick = { viewModel.selectSubFilter(sub) },
                                    colors = ButtonDefaults.colors(
                                        containerColor = if (selected) GlobeColors.PrimaryContainer else GlobeColors.SurfaceContainerLow,
                                        contentColor = if (selected) GlobeColors.ElectricCyan else GlobeColors.OnSurfaceVariant,
                                        focusedContainerColor = GlobeColors.ElectricCyan,
                                        focusedContentColor = GlobeColors.OnPrimary,
                                    ),
                                ) {
                                    Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                                }
                            }
                        }
                    }
                }

                if (state.selectedSubFilter != CategorySubFilter.ALL && state.isLoadingSubFilter) {
                    item {
                        Text(tr("Loading...", "جارٍ التحميل..."), color = GlobeColors.ElectricCyan, fontSize = 16.sp)
                    }
                } else {
                    itemsIndexed(
                        activeTabRows,
                        key = { idx, row -> "tab_${state.selectedTab.name}_${state.selectedSubFilter.name}_${row.firstOrNull()?.id ?: idx}" },
                    ) { rowIndex, rowItems ->
                        if (rowIndex >= activeTabRows.lastIndex - 2) {
                            LaunchedEffect(state.selectedTab, state.selectedSubFilter, activeTabRows.size) {
                                viewModel.loadMoreForTab(state.selectedTab)
                            }
                        }
                        TvDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                    }
                }
                if (state.discovery.isLoadingMore) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            Text(tr("Loading more titles...", "جارٍ تحميل المزيد..."), color = GlobeColors.ElectricCyan, fontSize = 15.sp)
                        }
                    }
                }
            }

            HomeTab.CALENDAR -> {
                item {
                    Text(tr("Calendar — My Shows (Past 7 & Next 7 Days)", "جدول الحلقات — مسلسلاتي (آخر 7 والـ 7 أيام القادمة)"), fontSize = 24.sp, fontWeight = FontWeight.Black, color = GlobeColors.ElectricCyan)
                }
                if (!state.isTraktConnected) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(GlobeColors.SurfaceContainer)
                                .padding(24.dp),
                        ) {
                            Text(tr("Connect Trakt.tv in Settings to see new & upcoming episodes for your shows.", "اربط حساب Trakt.tv من الإعدادات لعرض الحلقات الجديدة والقادمة لمسلسلاتك."), color = GlobeColors.OnSurfaceVariant, fontSize = 15.sp)
                        }
                    }
                } else if (state.isLoadingCalendar) {
                    item { Text(tr("Loading your Trakt episode calendar...", "جارٍ تحميل جدول حلقات Trakt..."), color = GlobeColors.ElectricCyan, fontSize = 16.sp) }
                } else if (state.calendarEpisodes.isEmpty()) {
                    item { Text(tr("No episodes airing in this 14-day window.", "لا توجد حلقات تُعرض خلال هذه الفترة (14 يوماً)."), color = GlobeColors.OnSurfaceVariant, fontSize = 15.sp) }
                } else {
                    items(state.calendarEpisodes, key = { "tv_cal_${it.discoveryId}_${it.season}_${it.episode}_${it.airDate}" }) { ep ->
                        val code = "S${ep.season.toString().padStart(2, '0')}E${ep.episode.toString().padStart(2, '0')}"
                        val posterModel = rememberTvImageRequest(ep.posterUrl, widthPx = 140, heightPx = 210)
                        Card(
                            onClick = { onOpenDiscoveryDetail(ep.discoveryId) },
                            border = CardDefaults.border(
                                focusedBorder = Border(
                                    border = BorderStroke(3.dp, GlobeColors.ElectricCyan),
                                    shape = RoundedCornerShape(12.dp),
                                ),
                            ),
                            scale = CardDefaults.scale(focusedScale = 1.0f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(GlobeColors.SurfaceContainer)
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AsyncImage(
                                    model = posterModel,
                                    contentDescription = ep.showTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(64.dp)
                                        .height(94.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(GlobeColors.SurfaceContainerHigh),
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(ep.showTitle, color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("$code · ${ep.episodeTitle.ifBlank { tr("Episode ${ep.episode}", "الحلقة ${ep.episode}") }}", color = GlobeColors.ElectricCyan, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(ep.airDate, color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(
                                        text = if (ep.isUpcoming) tr("Upcoming", "قادمة") else tr("Aired", "عُرضت"),
                                        color = if (ep.isUpcoming) Color(0xFFF5C518) else Color(0xFF66BB6A),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            HomeTab.TRAKT_LISTS -> {
                val selList = state.selectedTraktList
                if (selList != null) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(selList.name, fontSize = 24.sp, fontWeight = FontWeight.Black, color = GlobeColors.ElectricCyan)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                val isPinned = selList.listKey in state.pinnedTraktListKeys
                                Button(onClick = { viewModel.togglePinTraktList(selList) }) {
                                    Text(if (isPinned) tr("✓ Pinned on Home", "✓ مثبّتة في الرئيسية") else tr("📌 Pin to Home (max 3)", "📌 تثبيت في الرئيسية (بحد أقصى 3)"))
                                }
                                Button(onClick = { viewModel.openTraktList(null) }) {
                                    Text(tr("← Back to Lists", "→ العودة إلى القوائم"))
                                }
                            }
                        }
                    }
                    if (state.isLoadingTraktLists) {
                        item { Text(tr("Loading list items...", "جارٍ تحميل عناصر القائمة..."), color = GlobeColors.ElectricCyan) }
                    } else {
                        itemsIndexed(state.selectedTraktListItems.chunked(5)) { _, rowItems ->
                            TvDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                        }
                    }
                } else {
                    item {
                        Text(tr("Trakt Lists (Pin up to 3 to Home)", "قوائم Trakt (ثبّت حتى 3 في الرئيسية)"), fontSize = 24.sp, fontWeight = FontWeight.Black, color = GlobeColors.ElectricCyan)
                    }
                    if (state.isLoadingTraktLists) {
                        item { Text(tr("Loading Trakt lists...", "جارٍ تحميل قوائم Trakt..."), color = GlobeColors.ElectricCyan) }
                    } else if (state.myTraktLists.isEmpty() && state.popularTraktLists.isEmpty()) {
                        item {
                            Text(tr("Configure your Trakt Client ID in Settings to browse personal & popular Trakt lists.", "اربط حساب Trakt من الإعدادات لتصفح قوائمك الشخصية والقوائم الشائعة."), color = GlobeColors.OnSurfaceVariant, fontSize = 15.sp)
                        }
                    } else {
                        if (state.myTraktLists.isNotEmpty()) {
                            item { Text(tr("My Lists", "قوائمي"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface) }
                            items(state.myTraktLists, key = { "tv_my_${it.listKey}" }) { list ->
                                val isPinned = list.listKey in state.pinnedTraktListKeys
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(GlobeColors.SurfaceContainer)
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(list.name, color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                        Text(tr("${list.itemCount} items", "${list.itemCount} عنصر"), color = GlobeColors.OnSurfaceVariant, fontSize = 13.sp)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(onClick = { viewModel.openTraktList(list) }) { Text(tr("Open", "فتح")) }
                                        Button(onClick = { viewModel.togglePinTraktList(list) }) {
                                            Text(if (isPinned) tr("✓ Pinned", "✓ مثبّتة") else tr("📌 Pin", "📌 تثبيت"))
                                        }
                                    }
                                }
                            }
                        }
                        if (state.popularTraktLists.isNotEmpty()) {
                            item { Text(tr("Popular Trakt Lists", "قوائم Trakt الشائعة"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface) }
                            items(state.popularTraktLists, key = { "tv_pop_${it.listKey}" }) { list ->
                                val isPinned = list.listKey in state.pinnedTraktListKeys
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(GlobeColors.SurfaceContainer)
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(list.name, color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                        Text(tr("${list.itemCount} items · by ${list.ownerSlug}", "${list.itemCount} عنصر · بواسطة ${list.ownerSlug}"), color = GlobeColors.OnSurfaceVariant, fontSize = 13.sp)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(onClick = { viewModel.openTraktList(list) }) { Text(tr("Open", "فتح")) }
                                        Button(onClick = { viewModel.togglePinTraktList(list) }) {
                                            Text(if (isPinned) tr("✓ Pinned", "✓ مثبّتة") else tr("📌 Pin", "📌 تثبيت"))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            HomeTab.LIVE_TV -> {
                if (state.livePreview.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(GlobeColors.SurfaceContainer)
                                .padding(24.dp),
                        ) {
                            Text(tr("No M3U Live Channels Imported Yet", "لم يتم استيراد قنوات بث مباشر M3U بعد"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
                            Spacer(Modifier.height(8.dp))
                            Text(tr("Scan the TV QR code with your phone to add your M3U / M3U8 playlist.", "امسح رمز QR بهاتفك لإضافة قائمة M3U / M3U8 الخاصة بك."), color = GlobeColors.OnSurfaceVariant)
                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = onOpenPlaylists,
                                colors = ButtonDefaults.colors(
                                    containerColor = GlobeColors.ElectricCyan,
                                    contentColor = GlobeColors.OnPrimary,
                                    focusedContainerColor = GlobeColors.ElectricCyan,
                                    focusedContentColor = GlobeColors.OnPrimary,
                                ),
                            ) {
                                Text(tr("Add M3U via Phone QR Code", "إضافة M3U عبر رمز QR بالهاتف"))
                            }
                        }
                    }
                } else {
                    item { TvMediaRow(tr("Live TV", "بث مباشر"), state.livePreview, onClick = { onOpenPlayer(it.id) }) }
                }
            }
        }
    }

    pendingRemoveCw?.let { cw ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xBB000000)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(460.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(GlobeColors.SurfaceContainerHigh)
                    .border(2.dp, GlobeColors.ElectricCyan, RoundedCornerShape(18.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val isSeriesCw = cw.contentType == ContentType.SERIES_EPISODE.name
                Text(tr("Continue Watching", "متابعة المشاهدة"), fontSize = 20.sp, fontWeight = FontWeight.Black, color = GlobeColors.ElectricCyan)
                Text(tr("Manage \"${cw.title}\" in Continue Watching:", "إدارة \"${cw.title}\" في متابعة المشاهدة:"), color = GlobeColors.OnSurface, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            viewModel.markContinueWatchingAsWatched(cw)
                            pendingRemoveCw = null
                        },
                        colors = ButtonDefaults.colors(
                            containerColor = GlobeColors.ElectricCyan,
                            contentColor = GlobeColors.OnPrimary,
                            focusedContainerColor = Color.White,
                            focusedContentColor = Color(0xFF0A0A0F),
                        ),
                    ) {
                        Text(if (isSeriesCw) tr("✓ Mark Series Watched", "✓ تحديد المسلسل كمشاهَد") else tr("✓ Mark Watched", "✓ تحديد كمشاهَد"), fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            viewModel.removeFromContinueWatching(cw, dropOnTrakt = false)
                            pendingRemoveCw = null
                        },
                        colors = ButtonDefaults.colors(
                            containerColor = Color(0xFFE53935),
                            contentColor = Color.White,
                            focusedContainerColor = Color(0xFFFF5252),
                            focusedContentColor = Color.White,
                        ),
                    ) {
                        Text(tr("Remove", "إزالة"), fontWeight = FontWeight.Bold)
                    }
                    if (state.isTraktConnected && isSeriesCw && !cw.imdbId.isNullOrBlank()) {
                        Button(
                            onClick = {
                                viewModel.removeFromContinueWatching(cw, dropOnTrakt = true)
                                pendingRemoveCw = null
                            },
                        ) {
                            Text(tr("Drop on Trakt", "إسقاط من Trakt"))
                        }
                    }
                    Button(onClick = { pendingRemoveCw = null }) {
                        Text(tr("Cancel", "إلغاء"))
                    }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvContinueWatchingRow(
    items: List<com.globeiptv.core.database.ContinueWatchingEntity>,
    onClick: (com.globeiptv.core.database.ContinueWatchingEntity) -> Unit,
    onLongClick: (com.globeiptv.core.database.ContinueWatchingEntity) -> Unit,
) {
    val cardShape = remember { RoundedCornerShape(GlobeMetrics.CardCornerRadius) }
    val cyanBorder = CardDefaults.border(
        focusedBorder = Border(border = BorderStroke(3.dp, GlobeColors.ElectricCyan), shape = cardShape),
    )
    val goldBorder = CardDefaults.border(
        focusedBorder = Border(border = BorderStroke(3.dp, Color(0xFFF5C518)), shape = cardShape),
    )
    val cardScale = CardDefaults.scale(focusedScale = 1.0f)
    val scrimBrush = remember {
        Brush.verticalGradient(colors = listOf(Color(0x22000000), Color(0xCC0A0E17)))
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(tr("Continue Watching", "متابعة المشاهدة"), fontSize = 20.sp, fontWeight = FontWeight.Black, color = GlobeColors.ElectricCyan)
            Text(tr("Long-press OK to remove", "اضغط مطولاً على OK للإزالة"), fontSize = 12.sp, color = GlobeColors.OnSurfaceVariant)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            items(items, key = { it.cwKey }, contentType = { "cw_card" }) { item ->
                val isUpNext = item.season != null && item.episode != null && item.resumePositionMs == 0L
                val progress = if (item.durationMs > 0L) {
                    (item.resumePositionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0.03f, 1f)
                } else {
                    0.15f
                }
                val epBadge = if (item.season != null && item.episode != null) {
                    val code = "S${item.season.toString().padStart(2, '0')}E${item.episode.toString().padStart(2, '0')}"
                    if (isUpNext) tr("UP NEXT · $code", "التالي · $code") else code
                } else null
                val imgModel = rememberTvImageRequest(item.backdropUrl ?: item.posterUrl, widthPx = 320, heightPx = 180)
                Card(
                    onClick = { onClick(item) },
                    onLongClick = { onLongClick(item) },
                    border = if (isUpNext) goldBorder else cyanBorder,
                    scale = cardScale,
                    modifier = Modifier.width(280.dp).height(158.dp),
                ) {
                    Box(Modifier.fillMaxSize().background(GlobeColors.SurfaceContainer)) {
                        AsyncImage(
                            model = imgModel,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(scrimBrush),
                        )
                        if (epBadge != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isUpNext) Color(0xFFF5C518) else GlobeColors.ElectricCyan)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(epBadge, color = Color(0xFF0A0A0F), fontSize = 11.sp, fontWeight = FontWeight.Black)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(0x99000000)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (isUpNext) {
                                Text(
                                    text = tr("Next episode ready", "الحلقة التالية جاهزة"),
                                    color = Color(0xFFF5C518),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color(0x44FFFFFF)),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(progress)
                                            .fillMaxHeight()
                                            .background(GlobeColors.ElectricCyan),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvWatchlistRow(
    items: List<com.globeiptv.core.database.FavoriteItemEntity>,
    onClick: (com.globeiptv.core.database.FavoriteItemEntity) -> Unit,
) {
    val cardShape = remember { RoundedCornerShape(GlobeMetrics.CardCornerRadius) }
    val cardBorder = CardDefaults.border(
        focusedBorder = Border(
            border = BorderStroke(3.dp, GlobeColors.ElectricCyan),
            shape = cardShape,
        ),
    )
    val cardScale = CardDefaults.scale(focusedScale = 1.0f)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr("My Watchlist", "قائمتي للمشاهدة"), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            items(items, key = { it.favKey }, contentType = { "poster_card" }) { fav ->
                val posterModel = rememberTvImageRequest(fav.posterUrl, widthPx = 180, heightPx = 270)
                Card(
                    onClick = { onClick(fav) },
                    border = cardBorder,
                    scale = cardScale,
                    modifier = Modifier.width(152.dp),
                ) {
                    Column(Modifier.background(GlobeColors.SurfaceContainer)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .background(GlobeColors.SurfaceContainerHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (posterModel != null) {
                                AsyncImage(
                                    model = posterModel,
                                    contentDescription = fav.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text(fav.title.take(2).uppercase(), color = GlobeColors.ElectricCyan, fontSize = 24.sp, fontWeight = FontWeight.Black)
                            }
                        }
                        Text(
                            text = fav.title,
                            color = GlobeColors.OnSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberTvImageRequest(
    url: String?,
    widthPx: Int = 180,
    heightPx: Int = 270,
): ImageRequest? {
    val context = LocalContext.current
    return remember(url, widthPx, heightPx) {
        if (url.isNullOrBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(url)
                .size(widthPx, heightPx)
                .precision(Precision.INEXACT)
                .allowRgb565(true)
                .crossfade(false)
                .build()
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvPopularServicesRow(
    selectedService: StreamingService?,
    onSelectService: (StreamingService?) -> Unit,
) {
    val serviceCardShape = remember { RoundedCornerShape(12.dp) }
    val serviceCardBorder = CardDefaults.border(
        focusedBorder = Border(
            border = BorderStroke(3.dp, GlobeColors.ElectricCyan),
            shape = serviceCardShape,
        ),
    )
    val serviceCardScale = CardDefaults.scale(focusedScale = 1.0f)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr("Popular Services", "المنصات الشهيرة"), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(StreamingService.entries, key = { it.name }) { service ->
                val isSelected = selectedService == service
                Card(
                    onClick = { onSelectService(service) },
                    border = serviceCardBorder,
                    scale = serviceCardScale,
                    modifier = Modifier.width(148.dp).height(58.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(if (isSelected) GlobeColors.ElectricCyan else Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        StreamingServiceLogo(service = service, isSelected = isSelected)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvFeaturedHeroBanner(
    item: DiscoveryItem,
    playlistsCount: Int,
    onOpenDetails: () -> Unit,
    onOpenPlaylists: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(GlobeColors.SurfaceContainer),
    ) {
        AsyncImage(
            model = rememberTvImageRequest(item.backdropUrl ?: item.posterUrl, widthPx = 720, heightPx = 405),
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(GlobeColors.NearBlack.copy(alpha = 0.94f), GlobeColors.NearBlack.copy(alpha = 0.35f)),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(0.68f)
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(tr("FEATURED • GLOBE IPTV", "مميز • GLOBE IPTV"), color = GlobeColors.ElectricCyan, fontSize = 13.sp, fontWeight = FontWeight.Black)
            Text(item.title, fontSize = 30.sp, fontWeight = FontWeight.Black, color = GlobeColors.OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            item.synopsis?.takeIf { it.isNotBlank() }?.let { syn ->
                Text(syn, color = GlobeColors.OnSurfaceVariant, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onOpenDetails,
                    colors = ButtonDefaults.colors(
                        containerColor = GlobeColors.ElectricCyan,
                        contentColor = GlobeColors.OnPrimary,
                        focusedContainerColor = GlobeColors.ElectricCyan,
                        focusedContentColor = GlobeColors.OnPrimary,
                    ),
                ) {
                    Text(tr("View Details & Sources", "عرض التفاصيل والمصادر"), fontWeight = FontWeight.Bold)
                }
                if (playlistsCount == 0) {
                    Button(onClick = onOpenPlaylists) {
                        Text(tr("Add M3U via QR", "إضافة M3U عبر QR"))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvDiscoveryRow(
    title: String,
    itemsList: List<DiscoveryItem>,
    onClick: (DiscoveryItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            items(itemsList, key = { it.id }) { item ->
                TvDiscoveryPosterCard(
                    item = item,
                    modifier = Modifier.width(152.dp),
                    onClick = { onClick(item) },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvDiscoveryGridRow(
    rowItems: List<DiscoveryItem>,
    onClick: (DiscoveryItem) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        rowItems.forEach { item ->
            TvDiscoveryPosterCard(
                item = item,
                modifier = Modifier.weight(1f),
                onClick = { onClick(item) },
            )
        }
        repeat(5 - rowItems.size) {
            Spacer(Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvDiscoveryPosterCard(
    item: DiscoveryItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cardShape = remember { RoundedCornerShape(GlobeMetrics.CardCornerRadius) }
    val cardBorder = CardDefaults.border(
        focusedBorder = Border(
            border = BorderStroke(3.dp, GlobeColors.ElectricCyan),
            shape = cardShape,
        ),
    )
    val cardScale = CardDefaults.scale(focusedScale = 1.0f)
    val posterModel = rememberTvImageRequest(item.posterUrl, widthPx = 180, heightPx = 270)
    Card(
        onClick = onClick,
        border = cardBorder,
        scale = cardScale,
        modifier = modifier,
    ) {
        Column(Modifier.background(GlobeColors.SurfaceContainer)) {
            Box {
                AsyncImage(
                    model = posterModel,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .background(GlobeColors.SurfaceContainerHigh),
                )
                item.rating?.let { r ->
                    Text(
                        text = "★ $r",
                        color = GlobeColors.ElectricCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(GlobeColors.NearBlack.copy(alpha = 0.85f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Column(Modifier.padding(10.dp)) {
                Text(
                    text = item.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = GlobeColors.OnSurface,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
                item.year?.let { y ->
                    Text(text = y.toString(), color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvMediaRow(
    title: String,
    itemsList: List<MediaEntryEntity>,
    onClick: (MediaEntryEntity) -> Unit,
) {
    val cardShape = remember { RoundedCornerShape(GlobeMetrics.CardCornerRadius) }
    val cardBorder = CardDefaults.border(
        focusedBorder = Border(
            border = BorderStroke(3.dp, GlobeColors.ElectricCyan),
            shape = cardShape,
        ),
    )
    val cardScale = CardDefaults.scale(focusedScale = 1.0f)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            items(itemsList, key = { it.id }) { entry ->
                val logoModel = rememberTvImageRequest(entry.logoUrl, widthPx = 240, heightPx = 360)
                Card(
                    onClick = { onClick(entry) },
                    border = cardBorder,
                    scale = cardScale,
                    modifier = Modifier.width(150.dp),
                ) {
                    Column(Modifier.background(GlobeColors.SurfaceContainer)) {
                        AsyncImage(
                            model = logoModel,
                            contentDescription = entry.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .background(GlobeColors.SurfaceContainerHigh),
                        )
                        Text(
                            text = entry.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = GlobeColors.OnSurface,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSearchScreen(
    onOpenDetail: (Long) -> Unit,
    onOpenDiscoveryDetail: (String) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val onlineResults by viewModel.onlineResults.collectAsStateWithLifecycle()
    val isSearchingOnline by viewModel.isSearchingOnline.collectAsStateWithLifecycle()
    val results = viewModel.results.collectAsLazyPagingItems()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(GlobeMetrics.TvOverscanPadding),
    ) {
        Text(tr("Search Movies, Series & Channels", "البحث في الأفلام والمسلسلات والقنوات"), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(GlobeColors.SurfaceContainer)
                .padding(14.dp),
        ) {
            if (query.isEmpty()) {
                Text(tr("Type a movie, TV series, K-Drama, or channel name...", "اكتب اسم فيلم أو مسلسل أو دراما كورية أو قناة..."), color = GlobeColors.OnSurfaceVariant, fontSize = 18.sp)
            }
            BasicTextField(
                value = query,
                onValueChange = viewModel::onQueryChanged,
                singleLine = true,
                textStyle = TextStyle(color = GlobeColors.OnSurface, fontSize = 18.sp),
                cursorBrush = SolidColor(GlobeColors.ElectricCyan),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(16.dp))
        if (isSearchingOnline && onlineResults.isEmpty()) {
            Text(tr("Searching IMDb & TVmaze...", "جارٍ البحث في IMDb و TVmaze..."), color = GlobeColors.ElectricCyan, fontSize = 16.sp)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (onlineResults.isNotEmpty()) {
                item {
                    Text(tr("Movies & TV Series (${onlineResults.size})", "الأفلام والمسلسلات (${onlineResults.size})"), color = GlobeColors.ElectricCyan, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                items(onlineResults.chunked(5)) { rowItems ->
                    TvDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                }
            }
            if (results.itemCount > 0) {
                item {
                    Text(tr("My M3U Subscriptions", "اشتراكاتي M3U"), color = GlobeColors.ElectricCyan, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                items(results.itemCount) { index ->
                    val item = results[index] ?: return@items
                    Button(
                        onClick = { onOpenDetail(item.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("${item.title}  •  ${item.groupName}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (!isSearchingOnline && query.trim().length >= 2 && onlineResults.isEmpty() && results.itemCount == 0) {
                item {
                    Text(tr("No results found for \"$query\".", "لم يتم العثور على نتائج لـ \"$query\"."), color = GlobeColors.OnSurfaceVariant, fontSize = 16.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvDiscoverScreen(
    onOpenDiscoveryDetail: (String) -> Unit,
    viewModel: DiscoverViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val genres = listOf(
        "Action", "Adventure", "Animation", "Comedy", "Crime", "Documentary",
        "Drama", "Family", "Fantasy", "Horror", "Mystery", "Romance", "Sci-Fi", "Thriller",
    )
    val years = listOf(2026, 2025, 2024, 2023, 2022, 2021, 2020, 2019, 2018, 2015, 2010, 2000)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(GlobeMetrics.TvOverscanPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(tr("Discover", "استكشف"), fontSize = 26.sp, fontWeight = FontWeight.Black, color = GlobeColors.OnSurface)
                Text(tr("${state.items.size} titles loaded • Scroll down for more", "تم تحميل ${state.items.size} عمل • مرّر للأسفل للمزيد"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
            }
            Button(onClick = viewModel::resetFilters) { Text(tr("Reset Filters", "إعادة ضبط الفلاتر")) }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(DiscoverTypeFilter.entries) { t ->
                Button(
                    onClick = { viewModel.updateFilter { it.copy(type = t) } },
                    colors = ButtonDefaults.colors(
                        containerColor = if (state.filter.type == t) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainerHigh,
                        contentColor = if (state.filter.type == t) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                        focusedContainerColor = GlobeColors.ElectricCyan,
                        focusedContentColor = GlobeColors.OnPrimary,
                    ),
                ) { Text(t.localizedLabel(LocalIsArabic.current), fontSize = 12.sp) }
            }
            items(DiscoverSortOption.entries) { s ->
                Button(
                    onClick = { viewModel.updateFilter { it.copy(sort = s) } },
                    colors = ButtonDefaults.colors(
                        containerColor = if (state.filter.sort == s) GlobeColors.PrimaryContainer else GlobeColors.SurfaceContainerHigh,
                        contentColor = if (state.filter.sort == s) GlobeColors.ElectricCyan else GlobeColors.OnSurface,
                        focusedContainerColor = GlobeColors.ElectricCyan,
                        focusedContentColor = GlobeColors.OnPrimary,
                    ),
                ) { Text("⇅ ${s.localizedLabel(LocalIsArabic.current)}", fontSize = 12.sp) }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Button(
                    onClick = { viewModel.updateFilter { it.copy(genre = null) } },
                    colors = ButtonDefaults.colors(
                        containerColor = if (state.filter.genre == null) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainer,
                        contentColor = if (state.filter.genre == null) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                    ),
                ) { Text(tr("All Genres", "كل التصنيفات"), fontSize = 11.sp) }
            }
            items(genres) { g ->
                Button(
                    onClick = { viewModel.updateFilter { it.copy(genre = if (it.genre == g) null else g) } },
                    colors = ButtonDefaults.colors(
                        containerColor = if (state.filter.genre == g) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainer,
                        contentColor = if (state.filter.genre == g) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                    ),
                ) { Text(translateGenre(g, LocalIsArabic.current), fontSize = 11.sp) }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Button(
                    onClick = { viewModel.updateFilter { it.copy(year = null) } },
                    colors = ButtonDefaults.colors(
                        containerColor = if (state.filter.year == null) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainer,
                        contentColor = if (state.filter.year == null) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                    ),
                ) { Text(tr("All Years", "كل السنوات"), fontSize = 11.sp) }
            }
            items(years) { y ->
                Button(
                    onClick = { viewModel.updateFilter { it.copy(year = if (it.year == y) null else y) } },
                    colors = ButtonDefaults.colors(
                        containerColor = if (state.filter.year == y) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainer,
                        contentColor = if (state.filter.year == y) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                    ),
                ) { Text(y.toString(), fontSize = 11.sp) }
            }
            items(StreamingService.entries) { svc ->
                Button(
                    onClick = { viewModel.updateFilter { it.copy(network = if (it.network == svc) null else svc) } },
                    colors = ButtonDefaults.colors(
                        containerColor = if (state.filter.network == svc) Color(0xFFE50914) else GlobeColors.SurfaceContainer,
                        contentColor = Color.White,
                    ),
                ) { Text(svc.displayName, fontSize = 11.sp) }
            }
        }

        if (state.isLoading && state.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(tr("Loading Discover catalog...", "جارٍ تحميل كتالوج الاستكشاف..."), color = GlobeColors.ElectricCyan, fontSize = 16.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                gridItemsIndexed(state.items, key = { idx, item -> "${item.id}_$idx" }) { index, item ->
                    if (index >= state.items.lastIndex - 10 && state.hasMore && !state.isLoadingMore) {
                        LaunchedEffect(state.items.size) { viewModel.loadNextPage() }
                    }
                    Surface(
                        onClick = { onOpenDiscoveryDetail(item.id) },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = GlobeColors.SurfaceContainer,
                            focusedContainerColor = GlobeColors.SurfaceContainerHigh,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            focusedBorder = Border(BorderStroke(2.dp, GlobeColors.ElectricCyan), shape = RoundedCornerShape(10.dp)),
                        ),
                    ) {
                        Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AsyncImage(
                                model = rememberTvImageRequest(item.posterUrl, widthPx = 240, heightPx = 360),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(GlobeColors.SurfaceContainerHigh),
                            )
                            Text(
                                text = item.title,
                                color = GlobeColors.OnSurface,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(item.year?.toString(), item.rating?.let { "★ %.1f".format(it) }).joinToString(" • "),
                                color = GlobeColors.OnSurfaceVariant,
                                fontSize = 10.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (state.isLoadingMore) {
                    item(span = { GridItemSpan(5) }) {
                        Box(Modifier.fillMaxWidth().padding(14.dp), contentAlignment = Alignment.Center) {
                            Text(tr("Loading more titles...", "جارٍ تحميل المزيد..."), color = GlobeColors.ElectricCyan, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvDetailScreen(
    entryId: Long?,
    discoveryId: String?,
    isAdminSignedIn: Boolean = false,
    canWatchStreams: Boolean = false,
    onRequireAuth: () -> Unit = {},
    onPlayEntry: (Long) -> Unit,
    onPlayDirectUrl: (String, String) -> Unit,
    onPlayTrailer: (String?, String) -> Unit,
    onOpenDiscoveryDetail: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: DetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(entryId, discoveryId) {
        if (entryId != null) {
            viewModel.loadEntry(entryId)
        } else if (discoveryId != null) {
            viewModel.loadDiscoveryItem(discoveryId)
        }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val title = state.metadata?.displayTitle ?: state.entry?.title ?: state.discoveryItem?.title.orEmpty()
    val posterUrl = state.metadata?.posterUrl ?: state.discoveryItem?.posterUrl ?: state.entry?.logoUrl
    val backdropUrl = state.metadata?.backdropUrl ?: posterUrl
    var showSourcesScreen by remember(entryId, discoveryId) { mutableStateOf(false) }

    BackHandler(enabled = showSourcesScreen) {
        viewModel.cancelScraperSources()
        showSourcesScreen = false
    }

    if (showSourcesScreen) {
        TvSourcesScreen(
            title = title,
            backdropUrl = backdropUrl,
            isSeries = state.discoveryItem?.contentType == ContentType.SERIES_EPISODE ||
                state.metadata?.contentType == ContentType.SERIES_EPISODE,
            selectedSeason = state.selectedSeason,
            selectedEpisode = state.selectedEpisode,
            isLoading = state.isResolvingScrapers,
            candidates = state.streamCandidates,
            statusNotes = state.providerStatusNotes,
            isAdminSignedIn = isAdminSignedIn,
            onBack = {
                viewModel.cancelScraperSources()
                showSourcesScreen = false
            },
            onRefresh = { viewModel.resolveScraperSources(clearExistingScrapers = true) },
            onOpenSettings = {
                viewModel.cancelScraperSources()
                showSourcesScreen = false
                onOpenSettings()
            },
            onSelectCandidate = { index, candidate ->
                if (candidate.isDirectM3u && state.entry != null) {
                    onPlayEntry(state.entry!!.id)
                } else {
                    val isSeriesPlay = state.discoveryItem?.contentType == ContentType.SERIES_EPISODE ||
                        state.metadata?.contentType == ContentType.SERIES_EPISODE
                    val nextEpCtx = if (isSeriesPlay) {
                        val maxEpCur = state.metadata?.seasonEpisodeCounts?.get(state.selectedSeason)
                            ?: state.seasonEpisodes.maxOfOrNull { it.episodeNumber }
                        val totalSeasons = state.metadata?.totalSeasons
                        val (nextS, nextE) = when {
                            maxEpCur != null && state.selectedEpisode < maxEpCur -> state.selectedSeason to (state.selectedEpisode + 1)
                            totalSeasons != null && state.selectedSeason < totalSeasons -> (state.selectedSeason + 1) to 1
                            maxEpCur == null -> state.selectedSeason to (state.selectedEpisode + 1)
                            else -> 0 to 0
                        }
                        if (nextS > 0 && nextE > 0) {
                            val nextEpName = if (nextS == state.selectedSeason) {
                                state.seasonEpisodes.firstOrNull { it.episodeNumber == nextE }?.name
                            } else null
                            com.globeiptv.core.player.NextEpisodeContext(
                                seriesTitle = title,
                                tmdbId = state.metadata?.tmdbId,
                                imdbId = state.metadata?.imdbId ?: state.discoveryItem?.imdbId,
                                year = state.metadata?.year ?: state.discoveryItem?.year,
                                category = state.discoveryItem?.category,
                                currentSeason = state.selectedSeason,
                                currentEpisode = state.selectedEpisode,
                                nextSeason = nextS,
                                nextEpisode = nextE,
                                nextEpisodeTitle = nextEpName,
                                totalSeasons = totalSeasons,
                                seasonEpisodeCounts = state.metadata?.seasonEpisodeCounts.orEmpty(),
                                watchedBaseKey = viewModel.seriesWatchedBaseKey(),
                            )
                        } else null
                    } else null
                    if (isSeriesPlay) {
                        viewModel.markEpisodeWatched(state.selectedSeason, state.selectedEpisode)
                    }
                    val mediaCtx = state.discoveryItem?.let { disc ->
                        com.globeiptv.core.player.PlaybackMediaContext(
                            cwKey = "disc_${disc.id}",
                            isDiscovery = true,
                            discoveryId = disc.id,
                            title = title,
                            posterUrl = posterUrl,
                            backdropUrl = state.metadata?.backdropUrl ?: disc.backdropUrl ?: posterUrl,
                            year = state.metadata?.year ?: disc.year,
                            rating = state.metadata?.imdbRating ?: state.metadata?.rating ?: disc.rating,
                            imdbId = state.metadata?.imdbId ?: disc.imdbId,
                            contentType = if (isSeriesPlay) ContentType.SERIES_EPISODE.name else ContentType.MOVIE.name,
                            category = disc.category.name,
                            season = if (isSeriesPlay) state.selectedSeason else null,
                            episode = if (isSeriesPlay) state.selectedEpisode else null,
                        )
                    }
                    StreamFailoverQueue.prepare(
                        list = state.streamCandidates,
                        selectedIndex = index,
                        imdbId = state.metadata?.imdbId ?: state.discoveryItem?.imdbId,
                        nextEpisode = nextEpCtx,
                        artworkUrl = state.metadata?.backdropUrl ?: posterUrl,
                        mediaContext = mediaCtx,
                    )
                    val playTitle = if (isSeriesPlay) {
                        "$title - S${state.selectedSeason.toString().padStart(2, '0')}E${state.selectedEpisode.toString().padStart(2, '0')}"
                    } else {
                        title
                    }
                    onPlayDirectUrl(playTitle, candidate.streamUrl)
                }
            },
        )
        return
    }

    fun openTrailer() {
        onPlayTrailer(state.metadata?.trailerYoutubeId, "$title ${state.metadata?.year ?: ""}".trim())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = GlobeMetrics.TvOverscanPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                AsyncImage(
                    model = posterUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(180.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlobeColors.SurfaceContainerHigh),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = title,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black,
                        color = GlobeColors.OnSurface,
                    )
                    val ratingVal = state.metadata?.imdbRating ?: state.metadata?.rating
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (ratingVal != null) {
                            Text(
                                text = "IMDb ★ $ratingVal",
                                color = Color(0xFF0A0A0F),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFFF5C518))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                        val metaLine = listOfNotNull(
                            state.metadata?.year?.toString(),
                            state.metadata?.runtime,
                            state.metadata?.genres?.take(3)?.joinToString(" • ")?.takeIf { it.isNotBlank() },
                        ).joinToString("  •  ")
                        if (metaLine.isNotBlank()) {
                            Text(metaLine, color = GlobeColors.OnSurfaceVariant, fontSize = 15.sp)
                        }
                    }
                    val synopsis = state.metadata?.synopsisAr ?: state.metadata?.synopsisEn
                    if (!synopsis.isNullOrBlank()) {
                        Text(synopsis, color = GlobeColors.OnSurfaceVariant, fontSize = 15.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                    state.metadata?.director?.takeIf { it.isNotBlank() }?.let { dir ->
                        Text(tr("Director: $dir", "المخرج: $dir"), color = GlobeColors.OnSurface, fontSize = 13.sp)
                    }
                    if (!state.metadata?.cast.isNullOrEmpty()) {
                        Text(tr("Cast: ${state.metadata!!.cast.joinToString(", ")}", "طاقم التمثيل: ${state.metadata!!.cast.joinToString("، ")}"), color = GlobeColors.OnSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    state.metadata?.awards?.takeIf { it.isNotBlank() }?.let { awards ->
                        Text(tr("Awards: $awards", "الجوائز: $awards"), color = GlobeColors.ElectricCyan, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(8.dp))
                    val isSeries = state.metadata?.contentType == ContentType.SERIES_EPISODE ||
                        state.discoveryItem?.contentType == ContentType.SERIES_EPISODE
                    if (isSeries) {
                        val realSeasons = when {
                            !state.metadata?.seasonEpisodeCounts.isNullOrEmpty() ->
                                state.metadata!!.seasonEpisodeCounts.keys.filter { it > 0 }.sorted()
                            (state.metadata?.totalSeasons ?: 0) > 0 ->
                                (1..state.metadata!!.totalSeasons!!).toList()
                            else -> emptyList()
                        }
                        if (realSeasons.isNotEmpty()) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                items(realSeasons, key = { "tv_season_tab_$it" }) { seasonNum ->
                                    val isSelected = seasonNum == state.selectedSeason
                                    val seasonWatched = viewModel.isSeasonWatched(seasonNum)
                                    val (sWatchedCount, sTotalCount) = viewModel.seasonWatchedStats(seasonNum)
                                    val tabLabel = when {
                                        seasonWatched -> tr("✓ Season $seasonNum", "✓ الموسم $seasonNum")
                                        sWatchedCount > 0 && sTotalCount > 0 -> tr("Season $seasonNum ($sWatchedCount/$sTotalCount)", "الموسم $seasonNum ($sWatchedCount/$sTotalCount)")
                                        else -> tr("Season $seasonNum", "الموسم $seasonNum")
                                    }
                                    Button(
                                        onClick = { viewModel.selectSeason(seasonNum) },
                                        colors = ButtonDefaults.colors(
                                            containerColor = when {
                                                isSelected -> GlobeColors.ElectricCyan
                                                seasonWatched -> Color(0xFF1B4332)
                                                else -> GlobeColors.SurfaceContainerHigh
                                            },
                                            contentColor = when {
                                                isSelected -> GlobeColors.OnPrimary
                                                seasonWatched -> Color(0xFF81C784)
                                                else -> GlobeColors.OnSurface
                                            },
                                            focusedContainerColor = GlobeColors.ElectricCyan,
                                            focusedContentColor = GlobeColors.OnPrimary,
                                        ),
                                    ) {
                                        Text(
                                            text = tabLabel,
                                            fontWeight = if (isSelected || seasonWatched) FontWeight.Black else FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val entry = state.entry
                        item {
                            Button(
                                onClick = {
                                    if (!canWatchStreams) {
                                        onRequireAuth()
                                    } else if (entry != null) {
                                        onPlayEntry(entry.id)
                                    } else {
                                        showSourcesScreen = true
                                        viewModel.resolveScraperSources(clearExistingScrapers = true)
                                    }
                                },
                                colors = ButtonDefaults.colors(
                                    containerColor = GlobeColors.ElectricCyan,
                                    contentColor = GlobeColors.OnPrimary,
                                    focusedContainerColor = GlobeColors.ElectricCyan,
                                    focusedContentColor = GlobeColors.OnPrimary,
                                ),
                            ) {
                                Text(tr("▶ Play Now", "▶ تشغيل الآن"), fontWeight = FontWeight.Bold)
                            }
                        }
                        item {
                            Button(
                                onClick = ::openTrailer,
                                colors = ButtonDefaults.colors(
                                    containerColor = Color(0xFFE50914),
                                    contentColor = Color.White,
                                    focusedContainerColor = GlobeColors.ElectricCyan,
                                    focusedContentColor = GlobeColors.OnPrimary,
                                ),
                            ) {
                                Text(tr("▶ Watch Trailer", "▶ مشاهدة الإعلان"), fontWeight = FontWeight.Bold)
                            }
                        }
                        item {
                            Button(
                                onClick = viewModel::toggleFavorite,
                                colors = ButtonDefaults.colors(
                                    containerColor = if (state.isFavorite) Color(0xFFFF4D6D) else GlobeColors.SurfaceContainerHigh,
                                    contentColor = GlobeColors.OnSurface,
                                    focusedContainerColor = GlobeColors.ElectricCyan,
                                    focusedContentColor = GlobeColors.OnPrimary,
                                ),
                            ) {
                                Text(if (state.isFavorite) tr("♥ Saved", "♥ محفوظ") else tr("♡ Favorite", "♡ المفضلة"))
                            }
                        }
                        item {
                            val (seriesWatchedCount, seriesTotalCount) = if (isSeries) viewModel.seriesWatchedStats() else (0 to 0)
                            val watchedLabel = if (isSeries) {
                                when {
                                    state.isWatched -> tr("✓ Series Watched", "✓ تمت مشاهدة المسلسل")
                                    seriesWatchedCount > 0 && seriesTotalCount > 0 -> tr("Mark Series Watched ($seriesWatchedCount/$seriesTotalCount)", "تحديد المسلسل كمشاهَد ($seriesWatchedCount/$seriesTotalCount)")
                                    else -> tr("Mark Series Watched", "تحديد المسلسل كمشاهَد")
                                }
                            } else {
                                if (state.isWatched) tr("✓ Watched", "✓ مشاهَد") else tr("Mark Watched", "تحديد كمشاهَد")
                            }
                            Button(
                                onClick = viewModel::toggleWatched,
                                colors = ButtonDefaults.colors(
                                    containerColor = if (state.isWatched) Color(0xFF1B4332) else GlobeColors.SurfaceContainerHigh,
                                    contentColor = if (state.isWatched) Color(0xFF81C784) else GlobeColors.OnSurface,
                                    focusedContainerColor = GlobeColors.ElectricCyan,
                                    focusedContentColor = GlobeColors.OnPrimary,
                                ),
                            ) {
                                Text(watchedLabel)
                            }
                        }
                        if (state.isTraktConnected) {
                            item {
                                var showTvRateDialog by remember { mutableStateOf(false) }
                                Button(
                                    onClick = { showTvRateDialog = true },
                                    colors = ButtonDefaults.colors(
                                        containerColor = GlobeColors.SurfaceContainerHigh,
                                        contentColor = Color(0xFFF5C518),
                                        focusedContainerColor = Color(0xFFF5C518),
                                        focusedContentColor = Color(0xFF0A0A0F),
                                    ),
                                ) {
                                    Text(state.lastSubmittedRating?.let { "★ $it/10" } ?: tr("★ Rate", "★ تقييم"))
                                }
                                if (showTvRateDialog) {
                                    androidx.compose.ui.window.Dialog(onDismissRequest = { showTvRateDialog = false }) {
                                        Column(
                                            modifier = Modifier
                                                .width(500.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(GlobeColors.SurfaceContainerHigh)
                                                .border(2.dp, Color(0xFFF5C518), RoundedCornerShape(16.dp))
                                                .padding(24.dp),
                                            verticalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            Text(tr("Rate \"$title\" on Trakt.tv", "قيّم \"$title\" على Trakt.tv"), fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color(0xFFF5C518))
                                            (1..10).chunked(5).forEach { rowScores ->
                                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    rowScores.forEach { score ->
                                                        Button(
                                                            onClick = {
                                                                viewModel.rateCurrentItem(score)
                                                                showTvRateDialog = false
                                                            },
                                                            modifier = Modifier.weight(1f),
                                                        ) {
                                                            Text("$score", fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                }
                                            }
                                            Button(onClick = { showTvRateDialog = false }) { Text(tr("Cancel", "إلغاء")) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val postWatchPrompt by viewModel.pendingPostWatchRating.collectAsStateWithLifecycle()
                    postWatchPrompt?.let { prompt ->
                        androidx.compose.ui.window.Dialog(onDismissRequest = viewModel::dismissPostWatchRating) {
                            Column(
                                modifier = Modifier
                                    .width(500.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(GlobeColors.SurfaceContainerHigh)
                                    .border(2.dp, Color(0xFFF5C518), RoundedCornerShape(16.dp))
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Text(tr("How was \"${prompt.title}\"? ★", "ما رأيك في \"${prompt.title}\"؟ ★"), fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color(0xFFF5C518))
                                (1..10).chunked(5).forEach { rowScores ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        rowScores.forEach { score ->
                                            Button(
                                                onClick = { viewModel.ratePromptItem(prompt, score) },
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text("$score", fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                                Button(onClick = viewModel::dismissPostWatchRating) { Text(tr("Skip", "تخطي")) }
                            }
                        }
                    }
                }
            }
        }
        // Visual Episode Picker Row for Series (Android TV)
        val isSeriesDetail = state.metadata?.contentType == ContentType.SERIES_EPISODE ||
            state.discoveryItem?.contentType == ContentType.SERIES_EPISODE
        val tvMaxEp = state.metadata?.seasonEpisodeCounts?.get(state.selectedSeason)?.takeIf { it > 0 }
            ?: state.seasonEpisodes.maxOfOrNull { it.episodeNumber }
        if (isSeriesDetail && (state.isLoadingSeasonEpisodes || state.seasonEpisodes.isNotEmpty() || (tvMaxEp != null && tvMaxEp > 0))) {
            item {
                val sInfo = state.selectedSeasonInfo
                    ?: state.metadata?.seasons?.firstOrNull { it.seasonNumber == state.selectedSeason }
                val isSelectedSeasonWatched = viewModel.isSeasonWatched(state.selectedSeason)
                val (sWatched, sTotal) = viewModel.seasonWatchedStats(state.selectedSeason)
                val epTotal = maxOf(sTotal, sInfo?.episodeCount ?: 0, state.seasonEpisodes.size, tvMaxEp ?: 0)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(GlobeColors.SurfaceContainer)
                            .border(
                                width = 1.dp,
                                color = if (isSelectedSeasonWatched) Color(0xFF4CAF50) else GlobeColors.OutlineVariant,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        sInfo?.posterUrl?.let { sPoster ->
                            AsyncImage(
                                model = sPoster,
                                contentDescription = sInfo.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(64.dp)
                                    .height(96.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(GlobeColors.SurfaceContainerHigh),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = sInfo?.name?.takeIf { it.isNotBlank() } ?: tr("Season ${state.selectedSeason}", "الموسم ${state.selectedSeason}"),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = GlobeColors.OnSurface,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                sInfo?.airDate?.takeIf { it.isNotBlank() }?.let { airDate ->
                                    Text("📅 $airDate", color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                                }
                                if (epTotal > 0) {
                                    Text(tr("$epTotal Episodes", "$epTotal حلقة"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                                }
                                sInfo?.rating?.let { r ->
                                    Text("★ $r", color = Color(0xFFF5C518), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                if (epTotal > 0) {
                                    Text(
                                        text = if (isSelectedSeasonWatched) tr("✓ Completed ($epTotal/$epTotal)", "✓ مكتمل ($epTotal/$epTotal)") else tr("$sWatched/$epTotal Watched", "تمت مشاهدة $sWatched/$epTotal"),
                                        color = if (isSelectedSeasonWatched) Color(0xFF66BB6A) else GlobeColors.ElectricCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            sInfo?.overview?.takeIf { it.isNotBlank() }?.let { ov ->
                                Text(
                                    text = ov,
                                    color = GlobeColors.OnSurfaceVariant,
                                    fontSize = 12.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Button(
                            onClick = { viewModel.toggleSeasonWatched(state.selectedSeason) },
                            colors = ButtonDefaults.colors(
                                containerColor = if (isSelectedSeasonWatched) Color(0xFF1B4332) else GlobeColors.SurfaceContainerHigh,
                                contentColor = if (isSelectedSeasonWatched) Color(0xFF81C784) else GlobeColors.ElectricCyan,
                                focusedContainerColor = GlobeColors.ElectricCyan,
                                focusedContentColor = GlobeColors.OnPrimary,
                            ),
                        ) {
                            Text(
                                text = if (isSelectedSeasonWatched) {
                                    tr("✓ Season ${state.selectedSeason} Watched", "✓ تمت مشاهدة الموسم ${state.selectedSeason}")
                                } else {
                                    tr("Mark Season ${state.selectedSeason} Watched", "تحديد الموسم ${state.selectedSeason} كمشاهَد")
                                },
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Text(
                        text = if (state.isLoadingSeasonEpisodes) {
                            tr("Loading Season ${state.selectedSeason} Episodes...", "جارٍ تحميل حلقات الموسم ${state.selectedSeason}...")
                        } else {
                            val epCount = if (state.seasonEpisodes.isNotEmpty()) state.seasonEpisodes.size else (tvMaxEp ?: 0)
                            tr("Episodes — Season ${state.selectedSeason} ($epCount)", "الحلقات — الموسم ${state.selectedSeason} ($epCount)")
                        },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlobeColors.OnSurface,
                    )
                    if (state.seasonEpisodes.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(state.seasonEpisodes, key = { "tv_s${it.seasonNumber}_e${it.episodeNumber}" }) { ep ->
                                val epWatchedKey = viewModel.episodeWatchedKey(ep.seasonNumber, ep.episodeNumber)
                                val isEpWatched = epWatchedKey != null && epWatchedKey in state.watchedEpisodeKeys
                                val isSelectedEp = ep.episodeNumber == state.selectedEpisode
                                Surface(
                                    onClick = {
                                        if (!canWatchStreams) {
                                            onRequireAuth()
                                        } else {
                                            viewModel.selectEpisode(ep.episodeNumber)
                                            showSourcesScreen = true
                                            viewModel.resolveScraperSources(
                                                season = ep.seasonNumber,
                                                episode = ep.episodeNumber,
                                                clearExistingScrapers = true,
                                            )
                                        }
                                    },
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = if (isSelectedEp) GlobeColors.PrimaryContainer else GlobeColors.SurfaceContainer,
                                        focusedContainerColor = GlobeColors.SurfaceContainerHigh,
                                    ),
                                    border = ClickableSurfaceDefaults.border(
                                        focusedBorder = Border(BorderStroke(2.dp, GlobeColors.ElectricCyan), shape = RoundedCornerShape(12.dp)),
                                    ),
                                    modifier = Modifier.width(260.dp),
                                ) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(GlobeColors.SurfaceContainerHigh),
                                        ) {
                                            AsyncImage(
                                                model = ep.stillUrl ?: backdropUrl ?: posterUrl,
                                                contentDescription = ep.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(6.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(Color.Black.copy(alpha = 0.8f))
                                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                            ) {
                                                Text("E${ep.episodeNumber}", color = GlobeColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Black)
                                            }
                                            if (isEpWatched) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(6.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(0xDD1B5E20))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                ) {
                                                    Text(tr("✓ Watched", "✓ مشاهَدة"), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            ep.runtimeMinutes?.let { mins ->
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(6.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color.Black.copy(alpha = 0.8f))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                ) {
                                                    Text(tr("${mins}m", "${mins} د"), color = Color.White, fontSize = 10.sp)
                                                }
                                            }
                                        }
                                        Text(
                                            text = "${ep.episodeNumber}. ${ep.name}",
                                            color = if (isSelectedEp) GlobeColors.ElectricCyan else GlobeColors.OnSurface,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        ep.overview?.let { ov ->
                                            Text(
                                                text = ov,
                                                color = GlobeColors.OnSurfaceVariant,
                                                fontSize = 11.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else if (!state.isLoadingSeasonEpisodes && tvMaxEp != null && tvMaxEp > 0) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items((1..tvMaxEp).toList(), key = { "tv_ep_chip_s${state.selectedSeason}_e$it" }) { epNum ->
                                val isSelectedEp = epNum == state.selectedEpisode
                                Button(
                                    onClick = {
                                        if (!canWatchStreams) {
                                            onRequireAuth()
                                        } else {
                                            viewModel.selectEpisode(epNum)
                                            showSourcesScreen = true
                                            viewModel.resolveScraperSources(
                                                season = state.selectedSeason,
                                                episode = epNum,
                                                clearExistingScrapers = true,
                                            )
                                        }
                                    },
                                    colors = ButtonDefaults.colors(
                                        containerColor = if (isSelectedEp) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainerHigh,
                                        contentColor = if (isSelectedEp) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                                        focusedContainerColor = GlobeColors.ElectricCyan,
                                        focusedContentColor = GlobeColors.OnPrimary,
                                    ),
                                ) {
                                    Text(
                                        text = "E$epNum",
                                        fontWeight = if (isSelectedEp) FontWeight.Black else FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        // Casting Section (Directors, Writers, Actors)
        val castMembers = state.metadata?.castMembers.orEmpty()
        if (castMembers.isNotEmpty()) {
            item { TvCastingRow(castMembers) }
        }
        // Franchise / Collection Section
        if (state.franchiseItems.isNotEmpty()) {
            item {
                TvDiscoveryRow(
                    title = tr("More in this Series", "المزيد في هذه السلسلة"),
                    itemsList = state.franchiseItems,
                    onClick = { onOpenDiscoveryDetail(it.id) },
                )
            }
        }
        // More Like This Section
        if (state.similarItems.isNotEmpty()) {
            item {
                TvDiscoveryRow(
                    title = tr("More Like This", "أعمال مشابهة"),
                    itemsList = state.similarItems,
                    onClick = { onOpenDiscoveryDetail(it.id) },
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSourcesScreen(
    title: String,
    backdropUrl: String?,
    isSeries: Boolean,
    selectedSeason: Int,
    selectedEpisode: Int,
    isLoading: Boolean,
    candidates: List<com.globeiptv.core.model.StreamCandidate>,
    statusNotes: List<String>,
    isAdminSignedIn: Boolean = false,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectCandidate: (Int, com.globeiptv.core.model.StreamCandidate) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0C10)),
    ) {
        if (!backdropUrl.isNullOrBlank()) {
            AsyncImage(
                model = backdropUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.22f,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xCC090B0E), Color(0xF5090B0E)))),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(GlobeMetrics.TvOverscanPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onBack) { Text(tr("← Back", "→ رجوع")) }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.5.dp, GlobeColors.ElectricCyan, RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(candidates.size.toString(), color = GlobeColors.ElectricCyan, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Column {
                        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        if (isSeries) {
                            Text(tr("Season $selectedSeason • Episode $selectedEpisode", "الموسم $selectedSeason • الحلقة $selectedEpisode"), color = GlobeColors.ElectricCyan, fontSize = 13.sp)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onRefresh) { Text(tr("↻ Refresh", "↻ تحديث")) }
                    if (isAdminSignedIn) {
                        Button(onClick = onOpenSettings) { Text(tr("⚙ Providers", "⚙ المزوّدون")) }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(candidates) { index, candidate ->
                    val badge = remember(candidate) { com.globeiptv.core.model.StreamSourceRanker.analyze(candidate) }
                    val qualityColor = when (badge.qualityBadge) {
                        "4K" -> Color(0xFFF5C518)
                        "1080p" -> GlobeColors.ElectricCyan
                        "720p" -> Color(0xFF4CAF50)
                        else -> Color(0xFF90CAF9)
                    }
                    Surface(
                        onClick = { onSelectCandidate(index, candidate) },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color(0xCC181B22),
                            focusedContainerColor = GlobeColors.SurfaceContainerHigh,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            focusedBorder = Border(BorderStroke(2.dp, GlobeColors.ElectricCyan), shape = RoundedCornerShape(12.dp)),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(qualityColor.copy(alpha = 0.22f))
                                        .border(1.dp, qualityColor, RoundedCornerShape(5.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(badge.qualityBadge, color = qualityColor, fontSize = 12.sp, fontWeight = FontWeight.Black)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(GlobeColors.SurfaceContainerHigh)
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(badge.protocolBadge, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(if (badge.isArabicSubbed) Color(0x334CAF50) else Color(0x337C8AA6))
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = badge.languageBadge,
                                        color = if (badge.isArabicSubbed) Color(0xFF81C784) else Color(0xFFB0BEC5),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            Text(
                                text = candidate.sourceName,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (isLoading) {
                    item {
                        val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "sourcesLoading")
                        val sweepAngle by infiniteTransition.animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                                animation = androidx.compose.animation.core.tween(
                                    durationMillis = 900,
                                    easing = androidx.compose.animation.core.LinearEasing,
                                ),
                            ),
                            label = "sourcesSpinner",
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            androidx.compose.foundation.Canvas(modifier = Modifier.size(30.dp)) {
                                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                                    width = 3.dp.toPx(),
                                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                )
                                drawArc(
                                    color = GlobeColors.SurfaceContainerHigh,
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    style = stroke,
                                )
                                drawArc(
                                    color = GlobeColors.ElectricCyan,
                                    startAngle = sweepAngle,
                                    sweepAngle = 250f,
                                    useCenter = false,
                                    style = stroke,
                                )
                            }
                        }
                    }
                }

                if (!isLoading && candidates.isEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(tr("No playable sources found", "لم يتم العثور على مصادر تشغيل متاحة"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            statusNotes.take(5).forEach { note ->
                                Text(note, color = GlobeColors.OnSurfaceVariant, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvCastingRow(members: List<CastMember>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr("Casting", "طاقم التمثيل"), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(members, key = { "${it.name}_${it.role}" }) { member ->
                Column(
                    modifier = Modifier.width(104.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(GlobeColors.SurfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!member.photoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = member.photoUrl,
                                contentDescription = member.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            val initials = member.name.split(" ")
                                .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                                .take(2)
                                .joinToString("")
                            Text(initials, color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Black, fontSize = 20.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(member.name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = GlobeColors.OnSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        member.role,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (member.role == "Director") GlobeColors.ElectricCyan else GlobeColors.OnSurfaceVariant,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvTrailerScreen(
    youtubeId: String,
    title: String,
    onClose: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    var embedError by remember(youtubeId) { mutableStateOf<String?>(null) }
    val openExternalYoutube = {
        if (youtubeId.isNotBlank()) {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$youtubeId"))
                context.startActivity(intent)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(GlobeColors.SurfaceContainerLow)
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (title.isNotBlank()) tr("$title — Trailer", "$title — الإعلان") else tr("Trailer", "الإعلان"),
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (youtubeId.isNotBlank()) {
                    Button(
                        onClick = openExternalYoutube,
                        colors = ButtonDefaults.colors(
                            containerColor = GlobeColors.SurfaceContainerHigh,
                            contentColor = GlobeColors.ElectricCyan,
                            focusedContainerColor = GlobeColors.ElectricCyan,
                            focusedContentColor = GlobeColors.OnPrimary,
                        ),
                    ) {
                        Text(tr("Open in YouTube", "فتح في يوتيوب"), fontWeight = FontWeight.Bold)
                    }
                }
                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.colors(
                        containerColor = GlobeColors.ElectricCyan,
                        contentColor = GlobeColors.OnPrimary,
                        focusedContainerColor = GlobeColors.ElectricCyan,
                        focusedContentColor = GlobeColors.OnPrimary,
                    ),
                ) {
                    Text(tr("Close Trailer", "إغلاق الإعلان"), fontWeight = FontWeight.Bold)
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            if (youtubeId.isBlank()) {
                Text(tr("No trailer available for this title yet.", "لا يتوفر إعلان لهذا العمل حالياً."), color = GlobeColors.OnSurfaceVariant, fontSize = 18.sp)
            } else if (embedError != null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Text(
                        text = tr("YouTube blocked in-app playback ($embedError)", "حظر يوتيوب التشغيل داخل التطبيق ($embedError)"),
                        color = GlobeColors.OnSurface,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = tr("Press below to open this trailer in the YouTube app.", "اضغط بالأسفل لفتح الإعلان في تطبيق يوتيوب."),
                        color = GlobeColors.OnSurfaceVariant,
                        fontSize = 15.sp,
                    )
                    Button(
                        onClick = openExternalYoutube,
                        colors = ButtonDefaults.colors(
                            containerColor = GlobeColors.ElectricCyan,
                            contentColor = GlobeColors.OnPrimary,
                            focusedContainerColor = GlobeColors.ElectricCyan,
                            focusedContentColor = GlobeColors.OnPrimary,
                        ),
                    ) {
                        Text(tr("Open in YouTube", "فتح في يوتيوب"), fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                var playerViewRef by remember { mutableStateOf<YouTubePlayerView?>(null) }
                DisposableEffect(lifecycleOwner) {
                    onDispose {
                        playerViewRef?.let { view ->
                            lifecycleOwner.lifecycle.removeObserver(view)
                            view.release()
                        }
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        YouTubePlayerView(ctx).apply {
                            layoutParams = android.view.ViewGroup.LayoutParams(
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            setBackgroundColor(android.graphics.Color.BLACK)
                            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                            enableAutomaticInitialization = false
                            lifecycleOwner.lifecycle.addObserver(this)
                            val options = IFramePlayerOptions.Builder(ctx)
                                .controls(1)
                                .rel(0)
                                .ivLoadPolicy(3)
                                .autoplay(1)
                                .origin("https://${ctx.packageName}")
                                .build()
                            initialize(
                                object : AbstractYouTubePlayerListener() {
                                    override fun onReady(youTubePlayer: YouTubePlayer) {
                                        youTubePlayer.loadVideo(youtubeId, 0f)
                                    }

                                    override fun onError(
                                        youTubePlayer: YouTubePlayer,
                                        error: PlayerConstants.PlayerError,
                                    ) {
                                        embedError = error.name
                                    }
                                },
                                options,
                            )
                            playerViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

private enum class TvPlayerPopup {
    NONE,
    SOURCES,
    QUALITY,
    ASPECT,
    SPEED,
    AUDIO,
    SUBTITLES,
    SUB_SIZE,
    SUB_COLOR,
}

private data class TvMenuOption(
    val id: String,
    val label: String,
    val subtitle: String? = null,
    val isSelected: Boolean = false,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun tvFocusBtnColors(
    isSelected: Boolean = false,
    containerColor: Color = Color(0xCC1E2430),
) = ButtonDefaults.colors(
    containerColor = if (isSelected) GlobeColors.PrimaryContainer else containerColor,
    contentColor = if (isSelected) GlobeColors.ElectricCyan else Color.White,
    focusedContainerColor = GlobeColors.ElectricCyan,
    focusedContentColor = GlobeColors.OnPrimary,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun tvFocusBtnBorder() = ButtonDefaults.border(
    border = Border(
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
        shape = RoundedCornerShape(24.dp),
    ),
    focusedBorder = Border(
        border = BorderStroke(2.5.dp, Color.White),
        shape = RoundedCornerShape(24.dp),
    ),
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun tvFocusBtnScale() = ButtonDefaults.scale(focusedScale = 1.07f)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSelectionPopupOverlay(
    title: String,
    options: List<TvMenuOption>,
    onSelect: (TvMenuOption) -> Unit,
    onDismiss: () -> Unit,
    width: Dp = 480.dp,
) {
    val selectedIdx = options.indexOfFirst { it.isSelected }.let { if (it >= 0) it else 0 }
    val itemFocusRequesters = remember(options.size) { List(options.size) { FocusRequester() } }
    val closeFocusRequester = remember { FocusRequester() }

    LaunchedEffect(title, options.size) {
        delay(50L)
        if (options.isNotEmpty()) {
            runCatching { itemFocusRequesters[selectedIdx.coerceIn(0, options.lastIndex)].requestFocus() }
        } else {
            runCatching { closeFocusRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Back) {
                    onDismiss()
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(width)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xF5131924))
                .border(1.5.dp, GlobeColors.ElectricCyan.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    color = GlobeColors.ElectricCyan,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                )
                Button(
                    onClick = onDismiss,
                    colors = tvFocusBtnColors(),
                    border = tvFocusBtnBorder(),
                    scale = tvFocusBtnScale(),
                    modifier = Modifier.focusRequester(closeFocusRequester),
                ) {
                    Text(tr("Close", "إغلاق"), fontWeight = FontWeight.Bold)
                }
            }
            LazyColumn(
                modifier = Modifier.height((options.size.coerceIn(1, 7) * 56).dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(options) { idx, opt ->
                    Button(
                        onClick = { onSelect(opt) },
                        colors = tvFocusBtnColors(isSelected = opt.isSelected, containerColor = GlobeColors.SurfaceContainerHigh),
                        border = ButtonDefaults.border(
                            border = Border(
                                border = BorderStroke(
                                    width = if (opt.isSelected) 1.5.dp else 1.dp,
                                    color = if (opt.isSelected) GlobeColors.ElectricCyan else Color.White.copy(alpha = 0.14f),
                                ),
                                shape = RoundedCornerShape(12.dp),
                            ),
                            focusedBorder = Border(
                                border = BorderStroke(2.5.dp, Color.White),
                                shape = RoundedCornerShape(12.dp),
                            ),
                        ),
                        scale = ButtonDefaults.scale(focusedScale = 1.03f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(itemFocusRequesters[idx]),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = opt.label,
                                    fontWeight = if (opt.isSelected) FontWeight.Black else FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                opt.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                                    Text(
                                        text = sub,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (opt.isSelected) {
                                Text("✓", fontWeight = FontWeight.Black, fontSize = 18.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, UnstableApi::class)
@Composable
private fun TvPlayerScreen(
    entryId: Long?,
    directTitle: String?,
    directUrl: String?,
    castRequest: CastPlayRequest? = null,
    castReceiver: GlobeCastReceiver? = null,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    LaunchedEffect(entryId, directUrl, castRequest) {
        if (castRequest != null) {
            viewModel.playCastRequest(castRequest)
        } else if (entryId != null) {
            viewModel.playEntry(entryId)
        } else if (!directUrl.isNullOrBlank()) {
            viewModel.playDirectUrl(title = directTitle.orEmpty(), streamUrl = directUrl)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (viewModel.isCurrentPlaybackOwner()) {
                castReceiver?.updatePlaybackStatus(
                    isActive = false,
                    isPlaying = false,
                    isLive = false,
                    title = "",
                    positionMs = 0L,
                    durationMs = 0L,
                )
            }
            viewModel.saveProgressAndStop()
        }
    }
    val state by viewModel.playbackState.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val nextEpisodeContext by viewModel.nextEpisodeContext.collectAsStateWithLifecycle()
    val isLoadingNextEpisode by viewModel.isLoadingNextEpisode.collectAsStateWithLifecycle()
    val nextEpisodeError by viewModel.nextEpisodeError.collectAsStateWithLifecycle()
    val subFractionalSize = when (appSettings.subtitleSize) {
        SubtitleSizeOption.SMALL -> 0.044f
        SubtitleSizeOption.MEDIUM -> 0.058f
        SubtitleSizeOption.LARGE -> 0.072f
        SubtitleSizeOption.EXTRA_LARGE -> 0.088f
    }
    val subColorArgb = appSettings.subtitleColor.argb
    var aspectMode by remember { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var tvPlayerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    var showControls by remember { mutableStateOf(true) }

    LaunchedEffect(tvPlayerViewRef, aspectMode) {
        tvPlayerViewRef?.resizeMode = aspectMode
    }
    LaunchedEffect(tvPlayerViewRef, subFractionalSize, subColorArgb) {
        tvPlayerViewRef?.subtitleView?.apply {
            setApplyEmbeddedStyles(false)
            setFractionalTextSize(subFractionalSize)
            setStyle(
                CaptionStyleCompat(
                    subColorArgb,
                    android.graphics.Color.argb(175, 0, 0, 0),
                    android.graphics.Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    android.graphics.Color.BLACK,
                    null,
                ),
            )
        }
    }

    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            if (viewModel.isCurrentPlaybackOwner()) {
                viewModel.refreshPosition()
                if (tick % 3 == 0) {
                    val cur = viewModel.playbackState.value
                    castReceiver?.updatePlaybackStatus(
                        isActive = true,
                        isPlaying = cur.isPlaying || cur.playWhenReady,
                        isLive = cur.isLive,
                        title = cur.title,
                        positionMs = cur.positionMs,
                        durationMs = cur.durationMs,
                        playbackSpeed = cur.playbackSpeed,
                    )
                }
                tick++
            }
            val curForInterval = viewModel.playbackState.value
            val needsFastTick = showControls || !curForInterval.externalSubtitleUrl.isNullOrBlank()
            delay(if (needsFastTick) 200L else 1_000L)
        }
    }

    LaunchedEffect(castReceiver) {
        castReceiver?.remoteCommands?.collect { cmd ->
            when (cmd.action) {
                "toggle_play" -> {
                    viewModel.togglePlayPause()
                }
                "play" -> {
                    val cur = viewModel.playbackState.value
                    if (!(cur.isPlaying || cur.playWhenReady)) viewModel.togglePlayPause()
                }
                "pause" -> {
                    val cur = viewModel.playbackState.value
                    if (cur.isPlaying || cur.playWhenReady) viewModel.togglePlayPause()
                }
                "seek" -> {
                    viewModel.seekTo(cmd.valueLong)
                }
                "seek_by" -> {
                    viewModel.seekBy(cmd.valueLong)
                }
                "speed" -> {
                    viewModel.setPlaybackSpeed(cmd.valueFloat)
                }
                "subtitle" -> {
                    val url = cmd.string1
                    if (url.isNullOrBlank()) {
                        viewModel.disableSubtitles()
                    } else {
                        viewModel.loadExternalSubtitle(Uri.parse(url), cmd.string2 ?: "Subtitles")
                    }
                }
                "stop" -> {
                    castReceiver.updatePlaybackStatus(
                        isActive = false,
                        isPlaying = false,
                        isLive = false,
                        title = "",
                        positionMs = 0L,
                        durationMs = 0L,
                    )
                    viewModel.saveProgressAndStop()
                    onBack()
                }
            }
        }
    }

    val isEffectivelyPlaying = state.isPlaying || state.playWhenReady
    val seekStepSec = appSettings.seekStepSeconds.coerceIn(5, 60)
    val seekStepMs = seekStepSec * 1000L
    var activePopup by remember { mutableStateOf(TvPlayerPopup.NONE) }
    var interactionSeq by remember { mutableStateOf(0) }
    var seekHudText by remember { mutableStateOf<String?>(null) }
    var seekHudSeq by remember { mutableStateOf(0) }
    var seekBarFocused by remember { mutableStateOf(false) }

    val playerRootFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }

    fun bumpControlsTimer() {
        interactionSeq++
    }

    fun formatMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    fun performQuickSeek(deltaMs: Long) {
        viewModel.seekBy(deltaMs)
        val targetPos = (state.positionMs + deltaMs).coerceIn(0L, state.durationMs.coerceAtLeast(0L))
        val sign = if (deltaMs >= 0L) "+" else "-"
        val secs = kotlin.math.abs(deltaMs) / 1000L
        seekHudText = if (state.durationMs > 0L) {
            "$sign${secs}s  •  ${formatMs(targetPos)} / ${formatMs(state.durationMs)}"
        } else {
            "$sign${secs}s"
        }
        seekHudSeq++
    }

    // Auto-hide player HUD after 6 seconds of inactivity while playing (paused while any menu popup is open)
    LaunchedEffect(showControls, interactionSeq, isEffectivelyPlaying, activePopup) {
        if (showControls && isEffectivelyPlaying && activePopup == TvPlayerPopup.NONE) {
            delay(6000L)
            showControls = false
        }
    }

    // Auto-clear quick-seek HUD after 1.5s
    LaunchedEffect(seekHudSeq) {
        if (seekHudSeq > 0) {
            delay(1500L)
            seekHudText = null
        }
    }

    // Keep TV D-Pad focus anchored cleanly on Play/Pause when controls show, or on root Box when hidden
    LaunchedEffect(showControls, activePopup) {
        if (activePopup == TvPlayerPopup.NONE) {
            delay(60L)
            if (showControls) {
                runCatching { playPauseFocusRequester.requestFocus() }
            } else {
                runCatching { playerRootFocusRequester.requestFocus() }
            }
        }
    }

    BackHandler(enabled = activePopup != TvPlayerPopup.NONE || (showControls && isEffectivelyPlaying)) {
        when {
            activePopup != TvPlayerPopup.NONE -> {
                activePopup = TvPlayerPopup.NONE
                bumpControlsTimer()
            }
            showControls && isEffectivelyPlaying -> {
                showControls = false
            }
        }
    }

    val tvPlayerBtnColors = tvFocusBtnColors()
    val tvPlayerBtnBorder = tvFocusBtnBorder()
    val tvPlayerBtnScale = tvFocusBtnScale()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(playerRootFocusRequester)
            .focusable(enabled = !showControls && activePopup == TvPlayerPopup.NONE)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val k = keyEvent.key
                if (activePopup != TvPlayerPopup.NONE) {
                    return@onPreviewKeyEvent false
                }
                bumpControlsTimer()

                // Dedicated media keys always work regardless of HUD visibility
                when (k) {
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                        viewModel.togglePlayPause()
                        showControls = true
                        return@onPreviewKeyEvent true
                    }
                    Key.MediaFastForward -> {
                        performQuickSeek(seekStepMs)
                        return@onPreviewKeyEvent true
                    }
                    Key.MediaRewind -> {
                        performQuickSeek(-seekStepMs)
                        return@onPreviewKeyEvent true
                    }
                }

                // When controls are hidden: Left/Right seeks immediately; Up/Down/OK wakes controls
                if (!showControls) {
                    when (k) {
                        Key.DirectionRight -> {
                            performQuickSeek(seekStepMs)
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionLeft -> {
                            performQuickSeek(-seekStepMs)
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionCenter, Key.Enter, Key.DirectionUp, Key.DirectionDown -> {
                            showControls = true
                            return@onPreviewKeyEvent true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = viewModel.controller.getOrCreatePlayer()
                    useController = false
                    resizeMode = aspectMode
                    keepScreenOn = true
                    subtitleView?.apply {
                        setApplyEmbeddedStyles(false)
                        setFractionalTextSize(subFractionalSize)
                        setStyle(
                            CaptionStyleCompat(
                                subColorArgb,
                                android.graphics.Color.argb(175, 0, 0, 0),
                                android.graphics.Color.TRANSPARENT,
                                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                                android.graphics.Color.BLACK,
                                null,
                            ),
                        )
                    }
                    tvPlayerViewRef = this
                }
            },
            update = { pv ->
                // Read playerGeneration so Compose always re-runs update when ExoPlayer is rebuilt
                @Suppress("UNUSED_VARIABLE")
                val gen = state.playerGeneration
                val curPlayer = viewModel.controller.getOrCreatePlayer()
                if (pv.player !== curPlayer) {
                    pv.player = curPlayer
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Instant zero-rebuffer subtitle overlay (renders online/external SRT & VTT cues reliably on Android TV)
        val activeTvCue = state.activeCueText
        if (!activeTvCue.isNullOrBlank()) {
            val tvSubSp = when (appSettings.subtitleSize) {
                SubtitleSizeOption.SMALL -> 20.sp
                SubtitleSizeOption.MEDIUM -> 26.sp
                SubtitleSizeOption.LARGE -> 32.sp
                SubtitleSizeOption.EXTRA_LARGE -> 38.sp
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = 48.dp,
                        end = 48.dp,
                        bottom = if (showControls) 136.dp else 36.dp,
                    )
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xC4000000))
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(
                    text = activeTvCue,
                    color = Color(subColorArgb),
                    fontSize = tvSubSp,
                    lineHeight = tvSubSp * 1.28f,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = androidx.compose.ui.text.TextStyle(
                        shadow = androidx.compose.ui.graphics.Shadow(
                            color = Color.Black,
                            offset = androidx.compose.ui.geometry.Offset(2f, 2f),
                            blurRadius = 5f,
                        ),
                    ),
                )
            }
        }

        // Quick-Seek HUD toast when seeking via D-Pad Left/Right while controls are hidden
        AnimatedVisibility(
            visible = seekHudText != null && !showControls,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(250)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 56.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.82f))
                    .border(1.dp, GlobeColors.ElectricCyan.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text(
                    text = seekHudText.orEmpty(),
                    color = GlobeColors.ElectricCyan,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                )
                if (!state.isLive && state.durationMs > 0L) {
                    val progress = (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .width(340.dp)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White.copy(alpha = 0.25f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress)
                                .background(GlobeColors.ElectricCyan),
                        )
                    }
                }
            }
        }

        // Top Bar (Back + Title + Sources + Quality + Aspect Ratio + Speed + Audio + CC)
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(250)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.88f), Color.Transparent)))
                    .padding(horizontal = 36.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onBack,
                        colors = tvPlayerBtnColors,
                        border = tvPlayerBtnBorder,
                        scale = tvPlayerBtnScale,
                    ) { Text(tr("Back", "رجوع"), fontWeight = FontWeight.Bold) }
                    Text(
                        text = state.title,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(240.dp),
                    )
                    if (state.isLive) {
                        Text(tr("● LIVE", "● مباشر"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Black)
                    }
                }
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.availableSources.isNotEmpty()) {
                        item {
                            Button(
                                onClick = {
                                    bumpControlsTimer()
                                    activePopup = TvPlayerPopup.SOURCES
                                },
                                colors = tvPlayerBtnColors,
                                border = tvPlayerBtnBorder,
                                scale = tvPlayerBtnScale,
                            ) {
                                Icon(Icons.Rounded.Layers, contentDescription = "Sources", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("${state.activeSourceIndex + 1}/${state.availableSources.size} ▾", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (state.videoQualities.size > 1) {
                        item {
                            val activeQ = state.videoQualities.firstOrNull { it.isSelected }?.label ?: tr("Auto", "تلقائي")
                            Button(
                                onClick = {
                                    bumpControlsTimer()
                                    activePopup = TvPlayerPopup.QUALITY
                                },
                                colors = tvPlayerBtnColors,
                                border = tvPlayerBtnBorder,
                                scale = tvPlayerBtnScale,
                            ) {
                                Icon(Icons.Rounded.HighQuality, contentDescription = "Quality", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("$activeQ ▾")
                            }
                        }
                    }
                    item {
                        Button(
                            onClick = {
                                bumpControlsTimer()
                                activePopup = TvPlayerPopup.ASPECT
                            },
                            colors = tvPlayerBtnColors,
                            border = tvPlayerBtnBorder,
                            scale = tvPlayerBtnScale,
                        ) {
                            val label = when (aspectMode) {
                                AspectRatioFrameLayout.RESIZE_MODE_FILL -> tr("Fill", "ملء")
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> tr("Zoom", "تكبير")
                                else -> tr("Fit", "ملائمة")
                            }
                            Icon(Icons.Rounded.AspectRatio, contentDescription = "Aspect", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("$label ▾")
                        }
                    }
                    item {
                        Button(
                            onClick = {
                                bumpControlsTimer()
                                activePopup = TvPlayerPopup.SPEED
                            },
                            colors = tvPlayerBtnColors,
                            border = tvPlayerBtnBorder,
                            scale = tvPlayerBtnScale,
                        ) {
                            Icon(Icons.Rounded.Speed, contentDescription = "Speed", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("${state.playbackSpeed}x ▾")
                        }
                    }
                    if (state.audioTracks.size > 1) {
                        item {
                            Button(
                                onClick = {
                                    bumpControlsTimer()
                                    activePopup = TvPlayerPopup.AUDIO
                                },
                                colors = tvPlayerBtnColors,
                                border = tvPlayerBtnBorder,
                                scale = tvPlayerBtnScale,
                            ) {
                                val active = state.audioTracks.firstOrNull { it.isSelected }?.label ?: tr("Audio", "الصوت")
                                Icon(Icons.Rounded.Audiotrack, contentDescription = "Audio", modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("${active.take(12)} ▾")
                            }
                        }
                    }
                    item {
                        Button(
                            onClick = {
                                bumpControlsTimer()
                                activePopup = TvPlayerPopup.SUBTITLES
                            },
                            colors = tvPlayerBtnColors,
                            border = tvPlayerBtnBorder,
                            scale = tvPlayerBtnScale,
                        ) {
                            val activeLabel = state.externalSubtitleLabel
                                ?: state.subtitleTracks.firstOrNull { it.isSelected }?.label
                            Icon(Icons.Rounded.ClosedCaption, contentDescription = "Subtitles", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                when {
                                    activeLabel != null -> "${activeLabel.take(14)} ▾"
                                    state.onlineSubtitles.isNotEmpty() -> "${translateSubtitleLanguage(appSettings.subtitleLanguage, LocalIsArabic.current)} (${state.onlineSubtitles.size}) ▾"
                                    state.subtitleTracks.isEmpty() -> tr("Subtitles ▾", "الترجمة ▾")
                                    else -> tr("Off ▾", "إيقاف ▾")
                                },
                            )
                        }
                    }
                    item {
                        Button(
                            onClick = {
                                bumpControlsTimer()
                                activePopup = TvPlayerPopup.SUB_SIZE
                            },
                            colors = tvPlayerBtnColors,
                            border = tvPlayerBtnBorder,
                            scale = tvPlayerBtnScale,
                        ) {
                            Text(tr("Size: ${appSettings.subtitleSize.label} ▾", "الحجم: ${appSettings.subtitleSize.localizedLabel(true)} ▾"))
                        }
                    }
                    item {
                        Button(
                            onClick = {
                                bumpControlsTimer()
                                activePopup = TvPlayerPopup.SUB_COLOR
                            },
                            colors = tvPlayerBtnColors,
                            border = tvPlayerBtnBorder,
                            scale = tvPlayerBtnScale,
                        ) {
                            Text(tr("Color: ${appSettings.subtitleColor.label} ▾", "اللون: ${appSettings.subtitleColor.localizedLabel(true)} ▾"))
                        }
                    }
                    if (state.externalSubtitleLabel != null) {
                        item {
                            Button(
                                onClick = {
                                    bumpControlsTimer()
                                    viewModel.adjustSubtitleOffset(-500L)
                                },
                                colors = tvPlayerBtnColors,
                                border = tvPlayerBtnBorder,
                                scale = tvPlayerBtnScale,
                            ) {
                                Text(tr("Sync -0.5s", "تزامن -0.5 ث"))
                            }
                        }
                        item {
                            Button(
                                onClick = {
                                    bumpControlsTimer()
                                    viewModel.adjustSubtitleOffset(+500L)
                                },
                                colors = tvPlayerBtnColors,
                                border = tvPlayerBtnBorder,
                                scale = tvPlayerBtnScale,
                            ) {
                                val off = String.format(java.util.Locale.US, "%+.1fs", state.subtitleOffsetMs / 1000.0)
                                Text(tr("Sync +0.5s ($off)", "تزامن +0.5 ث ($off)"))
                            }
                        }
                    }
                }
            }
        }

        // Next Episode CTA during last 90 seconds (credits window) of a series episode (TV D-Pad friendly)
        val remainingMs = (state.durationMs - state.positionMs).coerceAtLeast(0L)
        val showNextEpisodeCta = nextEpisodeContext != null &&
            !state.isLive &&
            state.durationMs > 120_000L &&
            remainingMs <= 90_000L
        if (showNextEpisodeCta || isLoadingNextEpisode || nextEpisodeError != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 128.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                nextEpisodeError?.let { err ->
                    Text(
                        text = err,
                        color = GlobeColors.Error,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.82f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                nextEpisodeContext?.let { nextCtx ->
                    Button(
                        onClick = viewModel::playNextEpisode,
                        enabled = !isLoadingNextEpisode,
                        colors = ButtonDefaults.colors(
                            containerColor = GlobeColors.ElectricCyan,
                            contentColor = GlobeColors.OnPrimary,
                            focusedContainerColor = GlobeColors.ElectricCyan,
                            focusedContentColor = GlobeColors.OnPrimary,
                        ),
                    ) {
                        if (isLoadingNextEpisode) {
                            TvLoadingSpinner(color = GlobeColors.OnPrimary, size = 16.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Loading ${nextCtx.formattedNextCode()}...", "جارٍ تحميل ${nextCtx.formattedNextCode()}..."), fontWeight = FontWeight.Bold)
                        } else {
                            Text(tr("▶ Next Episode • ${nextCtx.formattedNextCode()}", "▶ الحلقة التالية • ${nextCtx.formattedNextCode()}"), fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
        }

        // Centered Buffering / Failover indicator (unified with MobilePlayerScreen)
        if (state.isBuffering || state.failoverStatus != null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TvLoadingSpinner(color = GlobeColors.ElectricCyan, size = 44.dp)
                state.failoverStatus?.let { msg ->
                    Text(
                        text = msg,
                        color = GlobeColors.ElectricCyan,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // Unified TV D-Pad Selection Popup Menus (auto-focuses current selection, Back restores focus)
        when (activePopup) {
            TvPlayerPopup.SOURCES -> {
                val opts = state.availableSources.mapIndexed { idx, c ->
                    TvMenuOption(
                        id = idx.toString(),
                        label = "${c.qualityLabel} • ${c.sourceName}",
                        isSelected = idx == state.activeSourceIndex,
                    )
                }
                TvSelectionPopupOverlay(
                    title = tr("Switch Source (${opts.size})", "تبديل المصدر (${opts.size})"),
                    options = opts,
                    width = 560.dp,
                    onSelect = { opt ->
                        opt.id.toIntOrNull()?.let(viewModel::switchSource)
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                    onDismiss = {
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                )
            }
            TvPlayerPopup.QUALITY -> {
                val opts = state.videoQualities.mapIndexed { idx, q ->
                    TvMenuOption(id = idx.toString(), label = q.label, isSelected = q.isSelected)
                }
                TvSelectionPopupOverlay(
                    title = tr("Video Quality", "جودة الفيديو"),
                    options = opts,
                    width = 420.dp,
                    onSelect = { opt ->
                        opt.id.toIntOrNull()?.let { state.videoQualities.getOrNull(it) }?.let {
                            viewModel.selectVideoQuality(it.maxHeight)
                        }
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                    onDismiss = {
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                )
            }
            TvPlayerPopup.ASPECT -> {
                val opts = listOf(
                    TvMenuOption("fit", tr("Fit (Original)", "ملائمة (الأصلي)"), isSelected = aspectMode == AspectRatioFrameLayout.RESIZE_MODE_FIT),
                    TvMenuOption("fill", tr("Fill (Stretch)", "ملء الشاشة"), isSelected = aspectMode == AspectRatioFrameLayout.RESIZE_MODE_FILL),
                    TvMenuOption("zoom", tr("Zoom (Crop)", "تكبير"), isSelected = aspectMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
                )
                TvSelectionPopupOverlay(
                    title = tr("Aspect Ratio", "نسبة العرض"),
                    options = opts,
                    width = 400.dp,
                    onSelect = { opt ->
                        aspectMode = when (opt.id) {
                            "fill" -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            "zoom" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                    onDismiss = {
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                )
            }
            TvPlayerPopup.SPEED -> {
                val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
                val opts = speeds.map { sp ->
                    TvMenuOption(
                        id = sp.toString(),
                        label = if (sp == 1.0f) tr("1.0x (Normal)", "1.0x (عادي)") else "${sp}x",
                        isSelected = kotlin.math.abs(state.playbackSpeed - sp) < 0.01f,
                    )
                }
                TvSelectionPopupOverlay(
                    title = tr("Playback Speed", "سرعة التشغيل"),
                    options = opts,
                    width = 380.dp,
                    onSelect = { opt ->
                        opt.id.toFloatOrNull()?.let(viewModel::setPlaybackSpeed)
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                    onDismiss = {
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                )
            }
            TvPlayerPopup.AUDIO -> {
                val opts = state.audioTracks.mapIndexed { idx, t ->
                    TvMenuOption(id = idx.toString(), label = t.label, isSelected = t.isSelected)
                }
                TvSelectionPopupOverlay(
                    title = tr("Audio Track", "مسار الصوت"),
                    options = opts,
                    width = 460.dp,
                    onSelect = { opt ->
                        opt.id.toIntOrNull()?.let { state.audioTracks.getOrNull(it) }?.let(viewModel::selectTrack)
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                    onDismiss = {
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                )
            }
            TvPlayerPopup.SUBTITLES -> {
                val hasActiveSub = state.externalSubtitleLabel != null || state.subtitleTracks.any { it.isSelected }
                val opts = buildList {
                    add(TvMenuOption("off", tr("Off (Disable Subtitles)", "إيقاف (تعطيل الترجمة)"), isSelected = !hasActiveSub))
                    state.subtitleTracks.forEachIndexed { idx, t ->
                        val ext = state.externalSubtitleLabel
                        if (ext != null && t.label.equals(ext, ignoreCase = true)) return@forEachIndexed
                        add(
                            TvMenuOption(
                                id = "emb:$idx",
                                label = t.label,
                                subtitle = tr("Embedded", "مدمجة"),
                                isSelected = state.externalSubtitleLabel == null && t.isSelected,
                            ),
                        )
                    }
                    state.onlineSubtitles.forEachIndexed { idx, sub ->
                        add(
                            TvMenuOption(
                                id = "onl:$idx",
                                label = sub.label,
                                subtitle = sub.syncBadge ?: sub.lang,
                                isSelected = state.externalSubtitleLabel == sub.label,
                            ),
                        )
                    }
                    if (!state.isLive) {
                        add(
                            TvMenuOption(
                                id = "refresh",
                                label = tr("↻ Auto-Search ${appSettings.subtitleLanguage} Subtitles", "↻ بحث تلقائي عن ترجمة ${translateSubtitleLanguage(appSettings.subtitleLanguage, true)}"),
                                subtitle = state.subtitleStatus,
                                isSelected = false,
                            ),
                        )
                    }
                }
                TvSelectionPopupOverlay(
                    title = tr("Subtitles", "الترجمة"),
                    options = opts,
                    width = 560.dp,
                    onSelect = { opt ->
                        when {
                            opt.id == "off" -> viewModel.disableSubtitles()
                            opt.id == "refresh" -> viewModel.refreshAutoSubtitles()
                            opt.id.startsWith("emb:") -> {
                                opt.id.removePrefix("emb:").toIntOrNull()?.let { state.subtitleTracks.getOrNull(it) }?.let(viewModel::selectTrack)
                            }
                            opt.id.startsWith("onl:") -> {
                                opt.id.removePrefix("onl:").toIntOrNull()?.let { state.onlineSubtitles.getOrNull(it) }?.let(viewModel::selectOnlineSubtitle)
                            }
                        }
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                    onDismiss = {
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                )
            }
            TvPlayerPopup.SUB_SIZE -> {
                val opts = SubtitleSizeOption.entries.map { sz ->
                    TvMenuOption(id = sz.name, label = sz.localizedLabel(LocalIsArabic.current), isSelected = appSettings.subtitleSize == sz)
                }
                TvSelectionPopupOverlay(
                    title = tr("Subtitle Size", "حجم الترجمة"),
                    options = opts,
                    width = 380.dp,
                    onSelect = { opt ->
                        runCatching { SubtitleSizeOption.valueOf(opt.id) }.getOrNull()?.let(viewModel::setSubtitleSize)
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                    onDismiss = {
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                )
            }
            TvPlayerPopup.SUB_COLOR -> {
                val opts = SubtitleColorOption.entries.map { col ->
                    TvMenuOption(id = col.name, label = col.localizedLabel(LocalIsArabic.current), isSelected = appSettings.subtitleColor == col)
                }
                TvSelectionPopupOverlay(
                    title = tr("Subtitle Color", "لون الترجمة"),
                    options = opts,
                    width = 380.dp,
                    onSelect = { opt ->
                        runCatching { SubtitleColorOption.valueOf(opt.id) }.getOrNull()?.let(viewModel::setSubtitleColor)
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                    onDismiss = {
                        activePopup = TvPlayerPopup.NONE
                        bumpControlsTimer()
                    },
                )
            }
            TvPlayerPopup.NONE -> Unit
        }

        // Bottom Controls Bar (Focusable Seekbar + -30s, -10s, Play/Pause, +10s, +30s)
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(250)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            LtrTemporalBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.90f))))
                    .padding(horizontal = 36.dp, vertical = 20.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.failoverStatus?.let { msg ->
                        Text(msg, color = GlobeColors.ElectricCyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    state.errorMessage?.let { err ->
                        Text(err, color = GlobeColors.Error, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (!state.isLive && state.durationMs > 0L) {
                        val progress = (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = if (seekBarFocused) 2.dp else 0.dp,
                                    color = if (seekBarFocused) GlobeColors.ElectricCyan else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .background(if (seekBarFocused) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                                .onFocusChanged { seekBarFocused = it.isFocused }
                                .focusable()
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (keyEvent.key) {
                                        Key.DirectionRight -> {
                                            bumpControlsTimer()
                                            viewModel.seekBy(seekStepMs)
                                            true
                                        }
                                        Key.DirectionLeft -> {
                                            bumpControlsTimer()
                                            viewModel.seekBy(-seekStepMs)
                                            true
                                        }
                                        Key.DirectionCenter, Key.Enter -> {
                                            bumpControlsTimer()
                                            viewModel.togglePlayPause()
                                            true
                                        }
                                        else -> false
                                    }
                                },
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (seekBarFocused) 10.dp else 6.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(GlobeColors.SurfaceContainerHigh),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(progress)
                                        .background(GlobeColors.ElectricCyan),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(formatMs(state.positionMs), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            if (seekBarFocused) {
                                Text("◀  -${seekStepSec}s / +${seekStepSec}s  ▶", color = GlobeColors.ElectricCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(formatMs(state.durationMs), color = GlobeColors.OnSurfaceVariant, fontSize = 14.sp)
                        }
                    }
                    val iconBtnBorder = androidx.tv.material3.IconButtonDefaults.border(
                        border = Border(
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                            shape = CircleShape,
                        ),
                        focusedBorder = Border(
                            border = BorderStroke(3.dp, Color.White),
                            shape = CircleShape,
                        ),
                    )
                    val iconBtnScale = androidx.tv.material3.IconButtonDefaults.scale(focusedScale = 1.16f)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.tv.material3.IconButton(
                            onClick = {
                                bumpControlsTimer()
                                viewModel.seekBy(-30_000L)
                            },
                            colors = androidx.tv.material3.IconButtonDefaults.colors(
                                containerColor = Color(0xCC1E2430),
                                contentColor = Color.White,
                                focusedContainerColor = GlobeColors.ElectricCyan,
                                focusedContentColor = GlobeColors.OnPrimary,
                            ),
                            border = iconBtnBorder,
                            scale = iconBtnScale,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.Rounded.Replay30, contentDescription = "Rewind 30s", modifier = Modifier.size(26.dp))
                        }
                        androidx.tv.material3.IconButton(
                            onClick = {
                                bumpControlsTimer()
                                viewModel.seekBy(-seekStepMs)
                            },
                            colors = androidx.tv.material3.IconButtonDefaults.colors(
                                containerColor = Color(0xCC1E2430),
                                contentColor = Color.White,
                                focusedContainerColor = GlobeColors.ElectricCyan,
                                focusedContentColor = GlobeColors.OnPrimary,
                            ),
                            border = iconBtnBorder,
                            scale = iconBtnScale,
                            modifier = Modifier.size(52.dp),
                        ) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "Rewind ${seekStepSec}s", modifier = Modifier.size(28.dp))
                        }
                        androidx.tv.material3.IconButton(
                            onClick = {
                                bumpControlsTimer()
                                viewModel.togglePlayPause()
                            },
                            modifier = Modifier
                                .size(64.dp)
                                .focusRequester(playPauseFocusRequester),
                            colors = androidx.tv.material3.IconButtonDefaults.colors(
                                containerColor = GlobeColors.ElectricCyan.copy(alpha = 0.22f),
                                contentColor = GlobeColors.ElectricCyan,
                                focusedContainerColor = GlobeColors.ElectricCyan,
                                focusedContentColor = GlobeColors.OnPrimary,
                            ),
                            border = iconBtnBorder,
                            scale = iconBtnScale,
                        ) {
                            Icon(
                                imageVector = if (isEffectivelyPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isEffectivelyPlaying) "Pause" else "Play",
                                modifier = Modifier.size(38.dp),
                            )
                        }
                        androidx.tv.material3.IconButton(
                            onClick = {
                                bumpControlsTimer()
                                viewModel.seekBy(seekStepMs)
                            },
                            colors = androidx.tv.material3.IconButtonDefaults.colors(
                                containerColor = Color(0xCC1E2430),
                                contentColor = Color.White,
                                focusedContainerColor = GlobeColors.ElectricCyan,
                                focusedContentColor = GlobeColors.OnPrimary,
                            ),
                            border = iconBtnBorder,
                            scale = iconBtnScale,
                            modifier = Modifier.size(52.dp),
                        ) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "Forward ${seekStepSec}s", modifier = Modifier.size(28.dp))
                        }
                        androidx.tv.material3.IconButton(
                            onClick = {
                                bumpControlsTimer()
                                viewModel.seekBy(30_000L)
                            },
                            colors = androidx.tv.material3.IconButtonDefaults.colors(
                                containerColor = Color(0xCC1E2430),
                                contentColor = Color.White,
                                focusedContainerColor = GlobeColors.ElectricCyan,
                                focusedContentColor = GlobeColors.OnPrimary,
                            ),
                            border = iconBtnBorder,
                            scale = iconBtnScale,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.Rounded.Forward30, contentDescription = "Forward 30s", modifier = Modifier.size(26.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvPlaylistsAndQrScreen(
    viewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val pairing by viewModel.pairingSession.collectAsStateWithLifecycle()
    val progress by viewModel.importProgress.collectAsStateWithLifecycle()
    val status by viewModel.statusMessage.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        viewModel.startQrPairing()
        onDispose { viewModel.stopQrPairing() }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(GlobeMetrics.TvOverscanPadding),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        LazyColumn(
            modifier = Modifier.weight(0.6f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(tr("M3U / M3U8 Subscriptions", "اشتراكات M3U / M3U8"), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
                Spacer(Modifier.height(8.dp))
                Text(tr("Load Free Public Channels (iptv-org)", "تحميل قنوات مجانية عامة (iptv-org)"), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GlobeColors.ElectricCyan)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { viewModel.loadFreePublicChannels(com.globeiptv.feature.playlists.PublicIptvPreset.ARABIC) },
                        colors = ButtonDefaults.colors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                    ) { Text(tr("Arabic TV", "قنوات عربية"), fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { viewModel.loadFreePublicChannels(com.globeiptv.feature.playlists.PublicIptvPreset.EGYPT) },
                    ) { Text(tr("Egypt TV", "قنوات مصرية")) }
                    Button(
                        onClick = { viewModel.loadFreePublicChannels(com.globeiptv.feature.playlists.PublicIptvPreset.GLOBAL) },
                    ) { Text(tr("Global TV", "قنوات عالمية")) }
                }
                Spacer(Modifier.height(8.dp))
                progress?.let { p ->
                    Text(
                        text = p.errorMessage ?: tr("Imported ${p.insertedCount} entries", "تم استيراد ${p.insertedCount} قناة/عنصر"),
                        color = if (p.errorMessage != null) GlobeColors.Error else GlobeColors.ElectricCyan,
                    )
                }
                status?.let { Text(it, color = GlobeColors.OnSurfaceVariant) }
            }
            items(playlists, key = { it.id }) { pl ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GlobeColors.SurfaceContainer)
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(pl.name, color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(tr("${pl.entryCount} entries", "${pl.entryCount} عنصر"), color = GlobeColors.OnSurfaceVariant)
                    }
                    Button(onClick = { viewModel.refreshPlaylist(pl) }) {
                        Text(tr("Refresh", "تحديث"))
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(0.4f)
                .clip(RoundedCornerShape(16.dp))
                .background(GlobeColors.SurfaceContainerHigh)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(tr("Add from Phone via QR", "إضافة من الهاتف عبر QR"), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GlobeColors.ElectricCyan)
            Spacer(Modifier.height(8.dp))
            Text(tr("Scan with any phone camera to send M3U URL", "امسح الرمز بكاميرا هاتفك لإرسال رابط M3U"), color = GlobeColors.OnSurfaceVariant, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            val url = pairing?.pairingUrl
            if (!url.isNullOrBlank()) {
                val qrBitmap = remember(url) { QrCodeGenerator.createBitmap(url, 400).asImageBitmap() }
                Image(
                    bitmap = qrBitmap,
                    contentDescription = "Pairing QR Code",
                    modifier = Modifier
                        .size(220.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Spacer(Modifier.height(12.dp))
                Text(url, color = GlobeColors.OnSurface, fontSize = 12.sp)
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = viewModel::startQrPairing) {
                Text(tr("Refresh QR Token", "تحديث رمز QR"))
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvFavoritesScreen(
    onOpenEntry: (Long) -> Unit,
    onOpenDiscovery: (String) -> Unit,
    viewModel: FavoritesViewModel = hiltViewModel(),
) {
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = GlobeMetrics.TvOverscanPadding,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Text(tr("Favorites", "المفضلة"), fontSize = 26.sp, fontWeight = FontWeight.Black, color = GlobeColors.ElectricCyan)
            Text(tr("${favorites.size} saved title(s)", "${favorites.size} عمل محفوظ"), color = GlobeColors.OnSurfaceVariant)
        }
        if (favorites.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(GlobeColors.SurfaceContainer)
                        .padding(24.dp),
                ) {
                    Text(tr("No Favorites Yet", "لا توجد مفضلات بعد"), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(tr("Open any Movie, TV Series, K-Drama, Kids title, or Channel and press 'Add to Favorites'.", "افتح أي فيلم أو مسلسل أو دراما كورية أو عمل أطفال أو قناة واضغط «المفضلة» لحفظه هنا."), color = GlobeColors.OnSurfaceVariant)
                }
            }
        } else {
            items(favorites.chunked(5)) { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    rowItems.forEach { fav ->
                        TvFavoritePosterCard(
                            fav = fav,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (fav.isDiscovery) {
                                    viewModel.ensureRegisteredForDetail(fav)?.let(onOpenDiscovery)
                                } else {
                                    fav.entryId?.let(onOpenEntry)
                                }
                            },
                        )
                    }
                    repeat(5 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvFavoritePosterCard(
    fav: FavoriteItemEntity,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        border = CardDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(GlobeMetrics.FocusBorderWidth, GlobeColors.ElectricCyan),
                shape = RoundedCornerShape(GlobeMetrics.CardCornerRadius),
            ),
        ),
        scale = CardDefaults.scale(focusedScale = GlobeMetrics.TvFocusScale),
        modifier = modifier,
    ) {
        Column(Modifier.background(GlobeColors.SurfaceContainer)) {
            Box {
                AsyncImage(
                    model = fav.posterUrl,
                    contentDescription = fav.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .background(GlobeColors.SurfaceContainerHigh),
                )
                fav.rating?.let { r ->
                    Text(
                        text = "★ $r",
                        color = Color(0xFF0A0A0F),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFF5C518))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Column(Modifier.padding(10.dp)) {
                Text(fav.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = GlobeColors.OnSurface, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                fav.year?.let { Text(it.toString(), color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp) }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvAccountScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val authState by viewModel.authUiState.collectAsStateWithLifecycle()
    val adminUsers by viewModel.adminUsersState.collectAsStateWithLifecycle()
    val providers by viewModel.scraperProviders.collectAsStateWithLifecycle()
    val status by viewModel.statusMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var isRegisterMode by remember { mutableStateOf(false) }
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var selectedIds by remember(providers) { mutableStateOf(providers.map { it.id }.toSet()) }

    LaunchedEffect(Unit) {
        viewModel.refreshOnlineSession()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = GlobeMetrics.TvOverscanPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(
                text = tr("Account", "الحساب"),
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                color = GlobeColors.OnSurface,
            )
            authState.info?.let { Text(it, color = GlobeColors.ElectricCyan, fontSize = 14.sp) }
            authState.error?.let { Text(it, color = GlobeColors.Error, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            status?.takeIf { it != authState.info }?.let { Text(it, color = GlobeColors.ElectricCyan, fontSize = 13.sp) }
        }

        // Cloud Account Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(GlobeColors.SurfaceContainer)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (settings.signedInUserName.isNotBlank() && settings.authToken.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(
                                imageVector = if (settings.isAdminSignedIn) Icons.Default.AdminPanelSettings else Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = if (settings.isAdminSignedIn) Color(0xFFF5C518) else GlobeColors.ElectricCyan,
                                modifier = Modifier.size(36.dp),
                            )
                            Column {
                                Text(settings.signedInUserName, color = GlobeColors.OnSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                val plan = settings.effectivePlan
                                val expLabel = when {
                                    settings.isAdminSignedIn -> tr("Admin • All Features", "مشرف • جميع المميزات")
                                    settings.planExpiresAt <= 0L -> tr("Lifetime", "مدى الحياة")
                                    else -> "Exp: ${java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(settings.planExpiresAt))}"
                                }
                                val provLabel = if (plan.maxProviders < 0) tr("Unlimited providers", "مزوّدون غير محدودين") else tr("${plan.maxProviders} providers", "${plan.maxProviders} مزوّد")
                                val perks = buildList {
                                    add(provLabel)
                                    if (plan.canCast) add(tr("Cast", "البث للتلفزيون"))
                                    if (plan.canDownload) add(tr("Downloads", "التحميلات"))
                                    if (plan.canLiveTv) add(tr("Live TV", "بث مباشر"))
                                }.joinToString(" • ")
                                Text(
                                    text = "${plan.localizedLabel(LocalIsArabic.current).uppercase()} ($expLabel) • $perks",
                                    color = if (settings.isAdminSignedIn || plan == com.globeiptv.core.model.SubscriptionPlan.ULTRA) Color(0xFFF5C518) else GlobeColors.ElectricCyan,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Button(onClick = viewModel::signOut) {
                            Text(tr("Sign Out", "تسجيل الخروج"), fontWeight = FontWeight.Bold)
                        }
                    }
                    var showChangePassword by remember { mutableStateOf(false) }
                    var currentPasswordInput by remember { mutableStateOf("") }
                    var newPasswordInput by remember { mutableStateOf("") }
                    var confirmPasswordInput by remember { mutableStateOf("") }
                    var localPasswordError by remember { mutableStateOf<String?>(null) }

                    LaunchedEffect(authState.info) {
                        if (authState.info?.contains("Password updated", ignoreCase = true) == true) {
                            currentPasswordInput = ""
                            newPasswordInput = ""
                            confirmPasswordInput = ""
                            localPasswordError = null
                            showChangePassword = false
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = viewModel::syncCloudNow,
                            enabled = !authState.isBusy,
                            colors = ButtonDefaults.colors(
                                containerColor = GlobeColors.ElectricCyan,
                                contentColor = GlobeColors.OnPrimary,
                            ),
                        ) {
                            Text(tr("Sync Cloud Now", "مزامنة السحابة الآن"), fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = {
                                showChangePassword = !showChangePassword
                                localPasswordError = null
                            },
                            enabled = !authState.isBusy,
                        ) {
                            Text(if (showChangePassword) tr("Hide Password", "إخفاء كلمة المرور") else tr("Change Password", "تغيير كلمة المرور"))
                        }
                    }
                    if (showChangePassword) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GlobeColors.SurfaceContainerLow)
                                .border(1.dp, GlobeColors.OutlineVariant, RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            if (currentPasswordInput.isEmpty()) Text(tr("Current password...", "كلمة المرور الحالية..."), color = GlobeColors.OnSurfaceVariant, fontSize = 14.sp)
                            BasicTextField(
                                value = currentPasswordInput,
                                onValueChange = { currentPasswordInput = it; localPasswordError = null },
                                singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                textStyle = androidx.compose.ui.text.TextStyle(color = GlobeColors.OnSurface, fontSize = 15.sp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GlobeColors.SurfaceContainerLow)
                                .border(1.dp, GlobeColors.OutlineVariant, RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            if (newPasswordInput.isEmpty()) Text(tr("New password (min 4 chars)...", "كلمة المرور الجديدة (4 أحرف على الأقل)..."), color = GlobeColors.OnSurfaceVariant, fontSize = 14.sp)
                            BasicTextField(
                                value = newPasswordInput,
                                onValueChange = { newPasswordInput = it; localPasswordError = null },
                                singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                textStyle = androidx.compose.ui.text.TextStyle(color = GlobeColors.OnSurface, fontSize = 15.sp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GlobeColors.SurfaceContainerLow)
                                .border(1.dp, GlobeColors.OutlineVariant, RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            if (confirmPasswordInput.isEmpty()) Text(tr("Confirm new password...", "تأكيد كلمة المرور الجديدة..."), color = GlobeColors.OnSurfaceVariant, fontSize = 14.sp)
                            BasicTextField(
                                value = confirmPasswordInput,
                                onValueChange = { confirmPasswordInput = it; localPasswordError = null },
                                singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                textStyle = androidx.compose.ui.text.TextStyle(color = GlobeColors.OnSurface, fontSize = 15.sp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        localPasswordError?.let { err ->
                            Text(err, color = GlobeColors.Error, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        val isArabic = LocalIsArabic.current
                        Button(
                            onClick = {
                                when {
                                    currentPasswordInput.isBlank() -> localPasswordError = trLang(isArabic, "Enter your current password", "أدخل كلمة المرور الحالية")
                                    newPasswordInput.length < 4 -> localPasswordError = trLang(isArabic, "New password must be at least 4 characters", "يجب أن تتكون كلمة المرور الجديدة من 4 أحرف على الأقل")
                                    newPasswordInput != confirmPasswordInput -> localPasswordError = trLang(isArabic, "New passwords do not match", "كلمتا المرور الجديدتان غير متطابقتين")
                                    else -> {
                                        localPasswordError = null
                                        viewModel.changeOnlinePassword(currentPasswordInput, newPasswordInput)
                                    }
                                }
                            },
                            enabled = !authState.isBusy,
                            colors = ButtonDefaults.colors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                        ) {
                            Text(tr("Update Password", "تحديث كلمة المرور"), fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { isRegisterMode = false },
                            colors = ButtonDefaults.colors(
                                containerColor = if (!isRegisterMode) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainerHigh,
                                contentColor = if (!isRegisterMode) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                            ),
                        ) { Text(tr("Sign In", "تسجيل الدخول"), fontWeight = FontWeight.Bold) }
                        Button(
                            onClick = { isRegisterMode = true },
                            colors = ButtonDefaults.colors(
                                containerColor = if (isRegisterMode) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainerHigh,
                                contentColor = if (isRegisterMode) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                            ),
                        ) { Text(tr("Create Account", "إنشاء حساب"), fontWeight = FontWeight.Bold) }
                    }
                    Text(
                        text = if (isRegisterMode) tr("Create a personal cloud account", "أنشئ حساباً سحابياً شخصياً") else tr("Sign in (Personal or Admin: navarisun)", "سجّل الدخول (حساب شخصي أو مشرف)"),
                        color = GlobeColors.OnSurfaceVariant,
                        fontSize = 13.sp,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GlobeColors.SurfaceContainerLow)
                            .border(1.dp, GlobeColors.OutlineVariant, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (usernameInput.isEmpty()) Text(tr("Username...", "اسم المستخدم..."), color = GlobeColors.OnSurfaceVariant, fontSize = 14.sp)
                        BasicTextField(
                            value = usernameInput,
                            onValueChange = { usernameInput = it },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = GlobeColors.OnSurface, fontSize = 15.sp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GlobeColors.SurfaceContainerLow)
                            .border(1.dp, GlobeColors.OutlineVariant, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (passwordInput.isEmpty()) Text(tr("Password...", "كلمة المرور..."), color = GlobeColors.OnSurfaceVariant, fontSize = 14.sp)
                        BasicTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            textStyle = androidx.compose.ui.text.TextStyle(color = GlobeColors.OnSurface, fontSize = 15.sp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Button(
                        onClick = {
                            if (isRegisterMode) viewModel.registerOnline(usernameInput, passwordInput)
                            else viewModel.loginOnline(usernameInput, passwordInput)
                        },
                        colors = ButtonDefaults.colors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                    ) {
                        Text(if (isRegisterMode) tr("Create Account", "إنشاء حساب") else tr("Sign In", "تسجيل الدخول"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Admin-Only Cloud Users Management (Cloudflare D1)
        if (settings.isAdminSignedIn) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlobeColors.SurfaceContainer)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tr("Admin — Cloud Users (${adminUsers.total})", "المشرف — مستخدمو السحابة (${adminUsers.total})"), color = Color(0xFFF5C518), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Button(onClick = { viewModel.loadAdminUsers() }) {
                            Text(tr("Refresh", "تحديث"))
                        }
                    }
                    adminUsers.error?.let { Text(it, color = GlobeColors.Error, fontSize = 13.sp) }
                    adminUsers.users.forEach { u ->
                        val isSelf = u.username.equals(settings.signedInUserName, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GlobeColors.SurfaceContainerLow)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "${u.username} (${u.role.uppercase()}) • ${u.plan.uppercase()}",
                                    color = if (u.isAdmin) Color(0xFFF5C518) else GlobeColors.OnSurface,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = (if (u.isActive) tr("Active", "نشط") else tr("Suspended", "موقوف")) +
                                        if (u.planExpiresAt > 0L) " • Expires ${java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(u.planExpiresAt))}" else " • Lifetime",
                                    color = if (u.isActive) Color(0xFF4ADE80) else GlobeColors.Error,
                                    fontSize = 12.sp,
                                )
                            }
                            if (!isSelf && !u.isAdmin) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(onClick = { viewModel.adminSetUserPlan(u.id, "free", 0) }) { Text("Free") }
                                    Button(onClick = { viewModel.adminSetUserPlan(u.id, "pro", 30) }) { Text("Pro 30d") }
                                    Button(onClick = { viewModel.adminSetUserPlan(u.id, "ultra", 30) }) { Text("Ultra 30d") }
                                    Button(onClick = { viewModel.adminSetUserPlan(u.id, "ultra", 0) }) { Text("Ultra ∞") }
                                    Button(onClick = { viewModel.setAdminUserActive(u.id, !u.isActive) }) {
                                        Text(if (u.isActive) tr("Suspend", "إيقاف") else tr("Activate", "تفعيل"))
                                    }
                                }
                            } else if (!isSelf) {
                                Text("Admin (Ultra ∞)", color = Color(0xFFF5C518), fontSize = 12.sp)
                            } else {
                                Text(tr("(You)", "(أنت)"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Admin-Only Provider Selection & JSON Export
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlobeColors.SurfaceContainer)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val allSelected = providers.isNotEmpty() && selectedIds.size == providers.size
                    Text(tr("Admin Provider Lab — Export providers.json", "مختبر المزوّدين — تصدير providers.json"), color = Color(0xFFF5C518), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(tr("Selected: ${selectedIds.size} / ${providers.size}", "المحدد: ${selectedIds.size} / ${providers.size}"), color = GlobeColors.ElectricCyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                selectedIds = if (allSelected) emptySet() else providers.map { it.id }.toSet()
                            },
                        ) {
                            Text(if (allSelected) tr("Unselect All", "إلغاء تحديد الكل") else tr("Select All", "تحديد الكل"))
                        }
                        Button(
                            onClick = {
                                val jsonOut = viewModel.buildSelectedProvidersFileJson(selectedIds)
                                val outDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                                val outFile = java.io.File(outDir, "providers.json")
                                val saved = runCatching {
                                    outFile.writeText(jsonOut, Charsets.UTF_8)
                                    true
                                }.getOrDefault(false)
                                exportStatus = if (saved) {
                                    "✓ Exported ${selectedIds.size} provider(s) to ${outFile.absolutePath}"
                                } else {
                                    "Failed to export providers.json"
                                }
                            },
                            colors = ButtonDefaults.colors(containerColor = Color(0xFFF5C518), contentColor = Color.Black),
                        ) {
                            Text(tr("Export JSON File", "تصدير ملف JSON"), fontWeight = FontWeight.Bold)
                        }
                    }
                    exportStatus?.let { Text(it, color = GlobeColors.ElectricCyan, fontSize = 13.sp) }
                    providers.forEach { p ->
                        val isSelected = p.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GlobeColors.SurfaceContainerLow)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, color = GlobeColors.OnSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text("${p.extract.mode} • ${p.baseUrl}", color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = {
                                    selectedIds = if (isSelected) selectedIds - p.id else selectedIds + p.id
                                },
                                colors = ButtonDefaults.colors(
                                    containerColor = if (isSelected) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainerHigh,
                                    contentColor = if (isSelected) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                                ),
                            ) {
                                Text(if (isSelected) tr("✓ Selected", "✓ محدد") else tr("Select", "تحديد"))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSettingsScreen(
    updateViewModel: UpdateViewModel,
    castIpAddress: String,
    onOpenPlaylists: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val providers by viewModel.scraperProviders.collectAsStateWithLifecycle()
    val testResults by viewModel.providerTestResults.collectAsStateWithLifecycle()
    val providerHealth by viewModel.providerHealth.collectAsStateWithLifecycle()
    val isCheckingHealth by viewModel.isCheckingProvidersHealth.collectAsStateWithLifecycle()
    val scraperImportState by viewModel.scraperImportState.collectAsStateWithLifecycle()
    val status by viewModel.statusMessage.collectAsStateWithLifecycle()
    val traktState by viewModel.traktUiState.collectAsStateWithLifecycle()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    var providersUrl by remember { mutableStateOf("") }
    var isUrlFieldFocused by remember { mutableStateOf(false) }
    val urlFocusRequester = remember { FocusRequester() }
    var settingsPopup by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(scraperImportState.successSeq) {
        if (scraperImportState.successSeq > 0) {
            providersUrl = ""
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = GlobeMetrics.TvOverscanPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(tr("Settings", "الإعدادات"), fontSize = 28.sp, fontWeight = FontWeight.Black, color = GlobeColors.ElectricCyan)
            status?.let { Text(translateUiStatus(it, LocalIsArabic.current), color = GlobeColors.ElectricCyan, fontSize = 14.sp) }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(GlobeColors.SurfaceContainer)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Language / اللغة", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(
                        AppLanguage.SYSTEM to tr("System Default", "لغة الجهاز (تلقائي)"),
                        AppLanguage.ARABIC to "العربية",
                        AppLanguage.ENGLISH to "English",
                    ).forEach { (lang, label) ->
                        val selected = settings.language == lang
                        Button(
                            onClick = { viewModel.setLanguage(lang) },
                            colors = ButtonDefaults.colors(
                                containerColor = if (selected) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainerHigh,
                                contentColor = if (selected) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                                focusedContainerColor = GlobeColors.ElectricCyan,
                                focusedContentColor = GlobeColors.OnPrimary,
                            ),
                        ) {
                            Text(label, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(GlobeColors.SurfaceContainer)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(tr("IMDb Metadata & Playback", "بيانات IMDb والتشغيل"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { viewModel.setImdbEnrichment(!settings.imdbEnrichmentEnabled) }) {
                        Text(tr("IMDb Auto-Info: ${if (settings.imdbEnrichmentEnabled) "ON" else "OFF"}", "معلومات IMDb التلقائية: ${if (settings.imdbEnrichmentEnabled) "مفعّل" else "معطّل"}"))
                    }
                    Button(onClick = { viewModel.setHideWatchedItems(!settings.hideWatchedItems) }) {
                        Text(tr("Hide Watched: ${if (settings.hideWatchedItems) "ON" else "OFF"}", "إخفاء المشاهَد: ${if (settings.hideWatchedItems) "مفعّل" else "معطّل"}"))
                    }
                    Button(onClick = { viewModel.setAutoResume(!settings.autoResumePlayback) }) {
                        Text(tr("Auto-Resume: ${if (settings.autoResumePlayback) "ON" else "OFF"}", "الاستئناف التلقائي: ${if (settings.autoResumePlayback) "مفعّل" else "معطّل"}"))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = viewModel::clearMetadataCache) {
                        Text(tr("Clear IMDb & Metadata Cache", "مسح ذاكرة التخزين المؤقت للبيانات"))
                    }
                    // Adult PIN removed per user request
                    if (settings.isAdminSignedIn) {
                        Button(onClick = onOpenPlaylists) {
                            Text(tr("JSON Scrapers (${providers.size}) / QR", "مزوّدو JSON (${providers.size}) / QR"))
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(GlobeColors.SurfaceContainer)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(tr("TRAKT.TV SYNC", "مزامنة TRAKT.TV"), fontSize = 16.sp, fontWeight = FontWeight.Black, color = GlobeColors.ElectricCyan)
                Text(
                    text = if (settings.isTraktConnected) {
                        tr("✓ Connected as @${settings.traktUsername.ifBlank { "user" }} — Syncs watched movies, episodes, Continue Watching, Watchlist & Calendar", "✓ متصل باسم @${settings.traktUsername.ifBlank { "user" }} — تتم مزامنة المشاهَد ومتابعة المشاهدة وقائمة المشاهدة وجدول الحلقات")
                    } else {
                        tr("Sign in with one click to sync your Trakt watched history, Continue Watching, Watchlist & Recommendations", "سجّل الدخول بضغطة واحدة لمزامنة سجل المشاهدة ومتابعة المشاهدة وقائمة المشاهدة والتوصيات")
                    },
                    color = GlobeColors.OnSurfaceVariant,
                    fontSize = 13.sp,
                )
                traktState.stats?.let { st ->
                    val hours = st.totalMinutes / 60L
                    val timeLabel = if (hours >= 24L) "${hours / 24L}d ${hours % 24L}h" else "${hours}h"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GlobeColors.SurfaceContainerHigh)
                            .padding(vertical = 12.dp, horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${st.moviesWatched}", color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Black, fontSize = 18.sp)
                            Text(tr("Movies", "أفلام"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${st.episodesWatched}", color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Black, fontSize = 18.sp)
                            Text(tr("Episodes", "حلقات"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(timeLabel, color = Color(0xFFF5C518), fontWeight = FontWeight.Black, fontSize = 18.sp)
                            Text(tr("Watch Time", "وقت المشاهدة"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${st.ratingsCount}", color = Color(0xFF66BB6A), fontWeight = FontWeight.Black, fontSize = 18.sp)
                            Text(tr("Ratings", "تقييمات"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                        }
                    }
                }
                traktState.deviceCode?.let { dc ->
                    val qrUrl = "https://api.qrserver.com/v1/create-qr-code/?size=220x220&margin=8&data=${android.net.Uri.encode(dc.verificationUrl)}"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF102030))
                            .border(2.dp, GlobeColors.ElectricCyan, RoundedCornerShape(12.dp))
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(132.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White)
                                .padding(6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = qrUrl,
                                contentDescription = "Scan to activate Trakt",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(tr("Scan QR code with your phone or visit:", "امسح رمز QR بهاتفك أو افتح الرابط:"), color = GlobeColors.OnSurfaceVariant, fontSize = 13.sp)
                            Text(dc.verificationUrl, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(tr("Enter code:", "أدخل الرمز:"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                            Text(dc.userCode, color = GlobeColors.ElectricCyan, fontSize = 32.sp, fontWeight = FontWeight.Black)
                        }
                        Button(
                            onClick = viewModel::cancelTraktDeviceLogin,
                            colors = tvFocusBtnColors(),
                            border = tvFocusBtnBorder(),
                            scale = tvFocusBtnScale(),
                        ) {
                            Text(tr("Cancel", "إلغاء"))
                        }
                    }
                }
                traktState.status?.let { Text(it, color = GlobeColors.ElectricCyan, fontSize = 13.sp) }
                traktState.error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 13.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!settings.isTraktConnected) {
                        Button(
                            onClick = { viewModel.startTraktDeviceLogin() },
                            enabled = !traktState.isBusy,
                            colors = tvFocusBtnColors(isSelected = true),
                            border = tvFocusBtnBorder(),
                            scale = tvFocusBtnScale(),
                        ) {
                            Text(if (traktState.isBusy) tr("Waiting for Trakt...", "بانتظار Trakt...") else tr("Sign in with Trakt", "تسجيل الدخول عبر Trakt"))
                        }
                    } else {
                        Button(
                            onClick = { viewModel.syncTraktNow() },
                            enabled = !traktState.isBusy,
                            colors = tvFocusBtnColors(isSelected = true),
                            border = tvFocusBtnBorder(),
                            scale = tvFocusBtnScale(),
                        ) {
                            Text(if (traktState.isBusy) tr("Syncing...", "جارٍ المزامنة...") else tr("Sync Now", "مزامنة الآن"))
                        }
                        Button(
                            onClick = viewModel::disconnectTrakt,
                            colors = tvFocusBtnColors(),
                            border = tvFocusBtnBorder(),
                            scale = tvFocusBtnScale(),
                        ) {
                            Text(tr("Disconnect Trakt", "فصل حساب Trakt"))
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(GlobeColors.SurfaceContainer)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(tr("SUBTITLES & PLAYBACK", "الترجمة والتشغيل"), fontSize = 16.sp, fontWeight = FontWeight.Black, color = GlobeColors.ElectricCyan)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Button(
                            onClick = { viewModel.setAutoEnableSubtitles(!settings.autoEnableSubtitles) },
                            colors = tvFocusBtnColors(isSelected = settings.autoEnableSubtitles),
                            border = tvFocusBtnBorder(),
                            scale = tvFocusBtnScale(),
                        ) {
                            Text(tr("Auto-Subtitles: ${if (settings.autoEnableSubtitles) "ON" else "OFF"}", "الترجمة التلقائية: ${if (settings.autoEnableSubtitles) "مفعّلة" else "معطّلة"}"))
                        }
                    }
                    item {
                        Button(
                            onClick = { settingsPopup = "player" },
                            colors = tvFocusBtnColors(),
                            border = tvFocusBtnBorder(),
                            scale = tvFocusBtnScale(),
                        ) {
                            Text(tr("Player: ${settings.defaultPlayer.label} ▾", "المشغل: ${settings.defaultPlayer.localizedLabel(true)} ▾"))
                        }
                    }
                    item {
                        Button(
                            onClick = { settingsPopup = "sub_lang" },
                            colors = tvFocusBtnColors(),
                            border = tvFocusBtnBorder(),
                            scale = tvFocusBtnScale(),
                        ) {
                            Text(tr("Subtitles: ${settings.subtitleLanguage} ▾", "الترجمة: ${translateSubtitleLanguage(settings.subtitleLanguage, true)} ▾"))
                        }
                    }
                    item {
                        Button(
                            onClick = { settingsPopup = "sub_size" },
                            colors = tvFocusBtnColors(),
                            border = tvFocusBtnBorder(),
                            scale = tvFocusBtnScale(),
                        ) {
                            Text(tr("Sub Size: ${settings.subtitleSize.label} ▾", "حجم الترجمة: ${settings.subtitleSize.localizedLabel(true)} ▾"))
                        }
                    }
                    item {
                        Button(
                            onClick = { settingsPopup = "sub_color" },
                            colors = tvFocusBtnColors(),
                            border = tvFocusBtnBorder(),
                            scale = tvFocusBtnScale(),
                        ) {
                            Text(tr("Sub Color: ${settings.subtitleColor.label} ▾", "لون الترجمة: ${settings.subtitleColor.localizedLabel(true)} ▾"))
                        }
                    }
                }
            }
        }

        if (settings.isAdminSignedIn) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlobeColors.SurfaceContainer)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(tr("JSON SCRAPER MANAGER (${providers.size}) — ADMIN ONLY", "إدارة مزوّدي JSON (${providers.size}) — للمشرف فقط"), fontSize = 16.sp, fontWeight = FontWeight.Black, color = GlobeColors.ElectricCyan)
                    Text(tr("Auto-syncs every 12h. Enter a providers.json URL, sync from GitHub, send via Phone QR, or add the free demo.", "مزامنة تلقائية كل 12 ساعة. أدخل رابط providers.json أو زامن من GitHub أو أرسله عبر QR."), color = GlobeColors.OnSurfaceVariant, fontSize = 13.sp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(GlobeColors.SurfaceContainerLow)
                        .border(
                            width = if (isUrlFieldFocused) 2.dp else 1.dp,
                            color = if (isUrlFieldFocused) GlobeColors.ElectricCyan else GlobeColors.OutlineVariant,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable { urlFocusRequester.requestFocus() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    if (providersUrl.isEmpty()) {
                        Text("https://example.com/providers.json", color = GlobeColors.OnSurfaceVariant, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = providersUrl,
                        onValueChange = { providersUrl = it },
                        singleLine = true,
                        enabled = !scraperImportState.isLoading,
                        textStyle = TextStyle(color = GlobeColors.OnSurface, fontSize = 14.sp),
                        cursorBrush = SolidColor(GlobeColors.ElectricCyan),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { viewModel.importProvidersFromUrl(providersUrl) },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(urlFocusRequester)
                            .onFocusChanged { isUrlFieldFocused = it.isFocused },
                    )
                }
                Text(
                    "Press OK on the box to type with remote, then press Done or select Import JSON URL.",
                    color = GlobeColors.OnSurfaceVariant,
                    fontSize = 12.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { viewModel.importProvidersFromUrl(providersUrl) },
                        enabled = !scraperImportState.isLoading,
                        colors = ButtonDefaults.colors(
                            containerColor = GlobeColors.ElectricCyan,
                            contentColor = GlobeColors.OnPrimary,
                            focusedContainerColor = GlobeColors.ElectricCyan,
                            focusedContentColor = GlobeColors.OnPrimary,
                        ),
                    ) {
                        if (scraperImportState.isLoading) {
                            TvLoadingSpinner(color = GlobeColors.OnPrimary, size = 16.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Importing...", "جارٍ الاستيراد..."), fontWeight = FontWeight.Bold)
                        } else {
                            Text(tr("Import JSON URL", "استيراد رابط JSON"), fontWeight = FontWeight.Bold)
                        }
                    }
                    Button(
                        onClick = onOpenPlaylists,
                        enabled = !scraperImportState.isLoading,
                    ) {
                        Text(tr("Send URL via Phone QR", "إرسال الرابط عبر QR"))
                    }
                    Button(
                        onClick = viewModel::syncDefaultProvidersNow,
                        enabled = !scraperImportState.isLoading,
                    ) {
                        Text(tr("Sync GitHub", "مزامنة GitHub"))
                    }
                }
                if (scraperImportState.isLoading || scraperImportState.message != null) {
                    val bannerBg = if (scraperImportState.isError) {
                        GlobeColors.Error.copy(alpha = 0.16f)
                    } else {
                        GlobeColors.ElectricCyan.copy(alpha = 0.14f)
                    }
                    val bannerBorder = if (scraperImportState.isError) {
                        GlobeColors.Error.copy(alpha = 0.65f)
                    } else {
                        GlobeColors.ElectricCyan.copy(alpha = 0.55f)
                    }
                    val textColor = if (scraperImportState.isError) GlobeColors.Error else GlobeColors.ElectricCyan
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(bannerBg)
                            .border(1.dp, bannerBorder, RoundedCornerShape(8.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (scraperImportState.isLoading) {
                            TvLoadingSpinner(color = GlobeColors.ElectricCyan, size = 18.dp)
                        }
                        Text(
                            text = scraperImportState.message.orEmpty(),
                            color = textColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (providers.isNotEmpty()) {
                    val onlineCnt = providerHealth.values.count { it.status == ProviderHealthStatus.ONLINE }
                    val movedCnt = providerHealth.values.count { it.status == ProviderHealthStatus.DOMAIN_CHANGED }
                    val blockedCnt = providerHealth.values.count { it.status == ProviderHealthStatus.BLOCKED }
                    val downCnt = providerHealth.values.count { it.status == ProviderHealthStatus.DOWN }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { viewModel.checkAllProvidersHealth() }) {
                            Text(if (isCheckingHealth) tr("Checking (${providers.size})...", "جارٍ الفحص (${providers.size})...") else tr("Check All Status (${providers.size})", "فحص حالة الجميع (${providers.size})"))
                        }
                        if (downCnt + blockedCnt > 0) {
                            Button(onClick = { viewModel.disableDownProviders() }) {
                                Text(tr("Disable Down (${downCnt + blockedCnt})", "تعطيل المتوقفة (${downCnt + blockedCnt})"))
                            }
                        }
                    }
                    if (providerHealth.isNotEmpty()) {
                        Text(
                            text = tr("● $onlineCnt Online   ↻ $movedCnt Domain Changed   ⚠ $blockedCnt Blocked   ✕ $downCnt Down", "● $onlineCnt يعمل   ↻ $movedCnt تغيّر النطاق   ⚠ $blockedCnt محظور   ✕ $downCnt متوقف"),
                            color = GlobeColors.OnSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                providers.forEach { p ->
                    val health = providerHealth[p.id]
                    val healthColor = when (health?.status) {
                        ProviderHealthStatus.ONLINE -> Color(0xFF4CAF50)
                        ProviderHealthStatus.DOMAIN_CHANGED -> Color(0xFFFFB300)
                        ProviderHealthStatus.BLOCKED -> Color(0xFFFF7043)
                        ProviderHealthStatus.DOWN -> GlobeColors.Error
                        ProviderHealthStatus.CHECKING -> GlobeColors.ElectricCyan
                        null -> GlobeColors.OnSurfaceVariant
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GlobeColors.SurfaceContainerHigh)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("${p.name} (${p.extract.mode})", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                            health?.let { h ->
                                val prefix = when (h.status) {
                                    ProviderHealthStatus.ONLINE -> "● "
                                    ProviderHealthStatus.DOMAIN_CHANGED -> "↻ "
                                    ProviderHealthStatus.BLOCKED -> "⚠ "
                                    ProviderHealthStatus.DOWN -> "✕ "
                                    ProviderHealthStatus.CHECKING -> "⏳ "
                                }
                                Text("$prefix${h.detail}", color = healthColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            testResults[p.id]?.let { res ->
                                Text(res, color = GlobeColors.ElectricCyan, fontSize = 12.sp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { viewModel.testProvider(p) }) { Text(tr("Test", "اختبار")) }
                            Button(onClick = { viewModel.toggleProviderEnabled(p.id, !p.enabled) }) {
                                Text(if (p.enabled) tr("ON", "مفعّل") else tr("OFF", "معطّل"))
                            }
                            Button(onClick = { viewModel.deleteProvider(p.id) }) { Text(tr("Delete", "حذف")) }
                        }
                    }
                }
            }
        }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(GlobeColors.SurfaceContainer)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(tr("App Updates (In-App Self-Updater)", "تحديثات التطبيق"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
                Text(
                    tr("Globe Cast Receiver: Active on $castIpAddress:8795 (discoverable by Globe IPTV Mobile)", "مستقبل بث Globe Cast: نشط على $castIpAddress:8795 (جاهز للاتصال من تطبيق الهاتف)"),
                    color = GlobeColors.ElectricCyan,
                    fontSize = 13.sp,
                )
                Text(
                    tr("Installed: v${updateViewModel.installedVersionName} (code ${updateViewModel.installedVersionCode})", "المثبّت: v${updateViewModel.installedVersionName} (الرمز ${updateViewModel.installedVersionCode})"),
                    color = GlobeColors.OnSurfaceVariant,
                    fontSize = 13.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { updateViewModel.checkForUpdate(AppPlatform.TV, silentOnError = false) },
                        colors = ButtonDefaults.colors(
                            containerColor = GlobeColors.ElectricCyan,
                            contentColor = GlobeColors.OnPrimary,
                            focusedContainerColor = GlobeColors.ElectricCyan,
                            focusedContentColor = GlobeColors.OnPrimary,
                        ),
                    ) {
                        Text(tr("Check for Updates", "فحص التحديثات"), fontWeight = FontWeight.Bold)
                    }
                    when (val st = updateState) {
                        is UpdateState.UpdateAvailable -> {
                            Button(onClick = updateViewModel::startDownload) {
                                Text(tr("Download v${st.manifest.versionName}", "تحميل v${st.manifest.versionName}"))
                            }
                        }
                        is UpdateState.ReadyToInstall -> {
                            Button(onClick = updateViewModel::installDownloadedApk) {
                                Text(tr("Install Update Now", "تثبيت التحديث الآن"))
                            }
                        }
                        is UpdateState.UpToDate -> {
                            Button(onClick = { updateViewModel.forceReinstallLatest(AppPlatform.TV) }) {
                                Text(tr("Reinstall Latest", "إعادة تثبيت الأحدث"))
                            }
                        }
                        else -> Unit
                    }
                }
                when (val st = updateState) {
                    is UpdateState.Checking -> Text(tr("Checking for updates...", "جارٍ التحقق من التحديثات..."), color = GlobeColors.ElectricCyan, fontSize = 13.sp)
                    is UpdateState.UpToDate -> Text(tr("Up to date (v${st.currentVersionName})", "محدّث إلى آخر إصدار (v${st.currentVersionName})"), color = GlobeColors.ElectricCyan, fontSize = 13.sp)
                    is UpdateState.Downloading -> Text(tr("Downloading APK... ${st.progressPercent}%", "جارٍ تحميل التحديث... ${st.progressPercent}%"), color = Color(0xFFF5C518), fontSize = 13.sp)
                    is UpdateState.Error -> Text(st.message, color = GlobeColors.Error, fontSize = 13.sp)
                    else -> Unit
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(GlobeColors.SurfaceContainer)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(tr("About Globe IPTV TV", "حول Globe IPTV للتلفزيون"), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
                Text(tr("Version ${updateViewModel.installedVersionName} • Author: Gamal Farag", "الإصدار ${updateViewModel.installedVersionName} • المطور: جمال فرج"), color = GlobeColors.OnSurfaceVariant)
                Text("Android 8.0+ TV Engine • 1M-Entry FTS5 Search • Free IMDb / Cinemeta / TVmaze", color = GlobeColors.OnSurfaceVariant, fontSize = 13.sp)
            }
        }
    }

    when (settingsPopup) {
        "player" -> TvSelectionPopupOverlay(
            title = tr("Default Player", "المشغل الافتراضي"),
            options = com.globeiptv.core.model.DefaultPlayerOption.entries.map { opt ->
                TvMenuOption(id = opt.name, label = opt.localizedLabel(LocalIsArabic.current), isSelected = settings.defaultPlayer == opt)
            },
            width = 400.dp,
            onSelect = { opt ->
                runCatching { com.globeiptv.core.model.DefaultPlayerOption.valueOf(opt.id) }.getOrNull()?.let(viewModel::setDefaultPlayer)
                settingsPopup = null
            },
            onDismiss = { settingsPopup = null },
        )
        "sub_lang" -> TvSelectionPopupOverlay(
            title = tr("Default Subtitle Language", "لغة الترجمة الافتراضية"),
            options = listOf("Arabic", "English", "French", "Auto").map { lang ->
                TvMenuOption(id = lang, label = translateSubtitleLanguage(lang, LocalIsArabic.current), isSelected = settings.subtitleLanguage == lang)
            },
            width = 400.dp,
            onSelect = { opt ->
                viewModel.setSubtitleLanguage(opt.id)
                settingsPopup = null
            },
            onDismiss = { settingsPopup = null },
        )
        "sub_size" -> TvSelectionPopupOverlay(
            title = tr("Default Subtitle Size", "حجم الترجمة الافتراضي"),
            options = SubtitleSizeOption.entries.map { sz ->
                TvMenuOption(id = sz.name, label = sz.localizedLabel(LocalIsArabic.current), isSelected = settings.subtitleSize == sz)
            },
            width = 400.dp,
            onSelect = { opt ->
                runCatching { SubtitleSizeOption.valueOf(opt.id) }.getOrNull()?.let(viewModel::setSubtitleSize)
                settingsPopup = null
            },
            onDismiss = { settingsPopup = null },
        )
        "sub_color" -> TvSelectionPopupOverlay(
            title = tr("Default Subtitle Color", "لون الترجمة الافتراضي"),
            options = SubtitleColorOption.entries.map { col ->
                TvMenuOption(id = col.name, label = col.localizedLabel(LocalIsArabic.current), isSelected = settings.subtitleColor == col)
            },
            width = 400.dp,
            onSelect = { opt ->
                runCatching { SubtitleColorOption.valueOf(opt.id) }.getOrNull()?.let(viewModel::setSubtitleColor)
                settingsPopup = null
            },
            onDismiss = { settingsPopup = null },
        )
    }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvAdultPinScreen(
    viewModel: AdultPinViewModel = hiltViewModel(),
) {
    val unlocked by viewModel.isUnlocked.collectAsStateWithLifecycle()
    val digits by viewModel.enteredDigits.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(GlobeMetrics.TvOverscanPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = if (unlocked) tr("Adult Section Unlocked", "تم فتح القسم المحمي") else if (viewModel.isPinConfigured) tr("Adult Section Locked", "القسم المحمي مقفل") else tr("Set 4-Digit Adult PIN", "تعيين رمز سري (4 أرقام)"),
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = GlobeColors.OnSurface,
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(4) { idx ->
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (idx < digits.length) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainerHigh),
                )
            }
        }
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = GlobeColors.Error)
        }
        Spacer(Modifier.height(20.dp))
        if (unlocked) {
            Button(onClick = viewModel::lock) { Text(tr("Lock Adult Section", "قفل القسم المحمي")) }
        } else {
            val rows = listOf(listOf('1', '2', '3'), listOf('4', '5', '6'), listOf('7', '8', '9'), listOf('C', '0', '<'))
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    row.forEach { ch ->
                        Button(
                            onClick = {
                                when (ch) {
                                    'C' -> viewModel.clear()
                                    '<' -> viewModel.backspace()
                                    else -> viewModel.appendDigit(ch)
                                }
                            },
                            modifier = Modifier.size(64.dp),
                        ) {
                            Text(ch.toString(), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvLoadingSpinner(
    color: Color,
    size: Dp = 18.dp,
) {
    val transition = rememberInfiniteTransition(label = "tv_spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "tv_spinner_angle",
    )
    Canvas(modifier = Modifier.size(size)) {
        drawArc(
            color = color.copy(alpha = 0.25f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
        )
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 220f,
            useCenter = false,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}
