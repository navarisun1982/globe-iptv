package com.globeiptv.mobile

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
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocalMovies
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonPin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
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
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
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
import com.globeiptv.core.designsystem.translateAspectMode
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
import com.globeiptv.feature.settings.ProviderLabUiState
import com.globeiptv.core.scraper.ProviderHealthStatus
import com.globeiptv.core.scraper.ScraperRepository
import com.globeiptv.feature.settings.SettingsViewModel
import com.globeiptv.feature.settings.UpdateViewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@HiltAndroidApp
class GlobeMobileApp : Application(), SingletonImageLoader.Factory {
    @Inject
    lateinit var scraperRepository: ScraperRepository

    @Inject
    lateinit var cloudSyncManager: com.globeiptv.feature.settings.CloudSyncManager

    @Inject
    lateinit var traktSyncManager: com.globeiptv.feature.settings.TraktSyncManager

    @Inject
    lateinit var unifiedCastManager: com.globeiptv.core.pairing.UnifiedCastSessionManager

    @Inject
    lateinit var castNotificationManager: CastNotificationManager

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            scraperRepository.autoSyncProvidersIfNeeded()
        }
        appScope.launch {
            unifiedCastManager.state.collect { castState ->
                castNotificationManager.update(castState)
            }
        }
        cloudSyncManager.pullInBackground {
            traktSyncManager.syncInBackgroundIfConnected()
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.10) // 10% RAM cap for Android 8 devices
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("globe_img_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L) // 64 MB disk cap
                    .build()
            }
            .build()
    }
}

private val GlobeMobileColorScheme = darkColorScheme(
    primary = GlobeColors.ElectricCyan,
    onPrimary = GlobeColors.OnPrimary,
    primaryContainer = GlobeColors.PrimaryContainer,
    onPrimaryContainer = GlobeColors.OnPrimaryContainer,
    secondary = GlobeColors.Secondary,
    background = GlobeColors.NearBlack,
    surface = GlobeColors.Surface,
    surfaceContainerLow = GlobeColors.SurfaceContainerLow,
    surfaceContainer = GlobeColors.SurfaceContainer,
    surfaceContainerHigh = GlobeColors.SurfaceContainerHigh,
    onSurface = GlobeColors.OnSurface,
    onSurfaceVariant = GlobeColors.OnSurfaceVariant,
    outline = GlobeColors.Outline,
    outlineVariant = GlobeColors.OutlineVariant,
    error = GlobeColors.Error,
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var unifiedCastManager: com.globeiptv.core.pairing.UnifiedCastSessionManager

    @Inject
    lateinit var appSettingsRepository: com.globeiptv.feature.settings.AppSettingsRepository

    @Volatile
    private var isOnPlayerRoute: Boolean = false

    private val openRemoteSeq = mutableStateOf(0)

    private val notificationPermissionLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (intent?.getBooleanExtra(CastNotificationManager.EXTRA_OPEN_REMOTE, false) == true) {
            openRemoteSeq.value += 1
        }
        setContent {
            val appSettings by appSettingsRepository.settings.collectAsStateWithLifecycle()
            GlobeLocaleProvider(language = appSettings.language) {
                MaterialTheme(colorScheme = GlobeMobileColorScheme) {
                    var showSplash by rememberSaveable { mutableStateOf(true) }
                    Box(modifier = Modifier.fillMaxSize()) {
                        GlobeMobileRoot(
                            unifiedCastManager = unifiedCastManager,
                            openRemoteSeq = openRemoteSeq.value,
                            onPlayerRouteChanged = { isOnPlayerRoute = it },
                        )
                        if (showSplash) {
                            GlobeMobileSplashOverlay(onFinished = { showSplash = false })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(CastNotificationManager.EXTRA_OPEN_REMOTE, false)) {
            openRemoteSeq.value += 1
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (isOnPlayerRoute && unifiedCastManager.state.value.isConnected && event.action == android.view.KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_VOLUME_UP -> {
                    unifiedCastManager.adjustVolume(+5)
                    return true
                }
                android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    unifiedCastManager.adjustVolume(-5)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

@Composable
private fun GlobeMobileSplashOverlay(onFinished: () -> Unit) {
    val context = LocalContext.current
    var started by remember { mutableStateOf(false) }
    var textVisible by remember { mutableStateOf(false) }
    var fadingOut by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val mp = runCatching {
            android.media.MediaPlayer.create(context, R.raw.globe_splash_chime)?.apply {
                setVolume(0.45f, 0.45f)
                setOnCompletionListener { runCatching { it.release() } }
                start()
            }
        }.getOrNull()
        onDispose {
            runCatching {
                if (mp?.isPlaying == true) mp.stop()
                mp?.release()
            }
        }
    }

    val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "splashOrbit")
    val orbitAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(durationMillis = 2200, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "orbitAngle",
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.08f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(durationMillis = 950),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "glowPulse",
    )
    val logoScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (started) 1f else 0.65f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessLow,
        ),
        label = "splashScale",
    )
    val titleAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (textVisible) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 550),
        label = "splashTitleAlpha",
    )
    val titleOffsetY by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (textVisible) 0f else 28f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 550),
        label = "splashTitleOffset",
    )
    val barProgress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 1650),
        label = "splashBar",
    )
    val overlayAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (fadingOut) 0f else 1f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 420),
        label = "splashOverlayAlpha",
    )

    LaunchedEffect(Unit) {
        started = true
        delay(320L)
        textVisible = true
        delay(1450L)
        fadingOut = true
        delay(440L)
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
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(
                modifier = Modifier.size(216.dp),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = size.minDimension / 2f
                    // Pulsing cyan radial ambient glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                GlobeColors.ElectricCyan.copy(alpha = 0.28f),
                                GlobeColors.ElectricCyan.copy(alpha = 0.06f),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = radius * glowPulse,
                        ),
                        radius = radius * glowPulse,
                    )
                    // Outer rotating dual neon orbital arcs
                    val strokeW = 3.5.dp.toPx()
                    val inset = 8.dp.toPx()
                    val arcSize = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
                    val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(Color.Transparent, GlobeColors.ElectricCyan, Color.White, Color.Transparent),
                        ),
                        startAngle = orbitAngle,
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
                        startAngle = orbitAngle + 180f,
                        sweepAngle = 75f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 2.dp.toPx(),
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        ),
                    )
                }
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(id = R.drawable.globe_splash_logo),
                    contentDescription = "Globe IPTV",
                    modifier = Modifier
                        .size(164.dp)
                        .graphicsLayer {
                            scaleX = logoScale
                            scaleY = logoScale
                        }
                        .clip(RoundedCornerShape(38.dp)),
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
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 4.sp,
                )
                Text(
                    text = tr("LIVE TV  •  MOVIES  •  SERIES", "بث مباشر  •  أفلام  •  مسلسلات"),
                    color = GlobeColors.ElectricCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.2.sp,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .width(150.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.12f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(barProgress)
                        .height(3.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(GlobeColors.ElectricCyan.copy(alpha = 0.5f), GlobeColors.ElectricCyan, Color.White),
                            ),
                        ),
                )
            }
        }
    }
}

@Composable
private fun GlobeMobileRoot(
    unifiedCastManager: com.globeiptv.core.pairing.UnifiedCastSessionManager,
    openRemoteSeq: Int = 0,
    onPlayerRouteChanged: (Boolean) -> Unit = {},
    homeViewModel: HomeViewModel = hiltViewModel(),
    updateViewModel: UpdateViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: "home"
    val isPlayerRoute = currentRoute.startsWith("player")
    val castState by unifiedCastManager.state.collectAsStateWithLifecycle()
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    val appSettings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val showUpdateDialog by updateViewModel.showDialog.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    LaunchedEffect(isPlayerRoute) {
        onPlayerRouteChanged(isPlayerRoute)
    }

    LaunchedEffect(openRemoteSeq) {
        if (openRemoteSeq > 0 && castState.isConnected && !isPlayerRoute) {
            val target = castState.activeMediaRoute
            if (!target.isNullOrBlank()) {
                navController.navigate(target) {
                    launchSingleTop = true
                }
            }
        }
    }

    val authUiState by settingsViewModel.authUiState.collectAsStateWithLifecycle()
    var showAuthGateDialog by remember { mutableStateOf(false) }
    var pendingPlayerRoute by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        updateViewModel.checkForUpdate(AppPlatform.MOBILE, silentOnError = true)
        settingsViewModel.refreshOnlineSession()
    }

    LaunchedEffect(appSettings.isSignedIn, appSettings.hasSeenAuthGate) {
        if (!appSettings.isSignedIn && !appSettings.hasSeenAuthGate) {
            showAuthGateDialog = true
        } else if (appSettings.isSignedIn) {
            showAuthGateDialog = false
            pendingPlayerRoute?.let { route ->
                pendingPlayerRoute = null
                navController.navigate(route)
            }
        }
    }

    fun guardedNavigatePlayer(route: String) {
        if (appSettings.canWatchStreams) {
            navController.navigate(route)
        } else {
            pendingPlayerRoute = route
            showAuthGateDialog = true
        }
    }

    if (showAuthGateDialog && !appSettings.isSignedIn) {
        var gateUser by remember { mutableStateOf("") }
        var gatePass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                settingsViewModel.markAuthGateSeen()
                pendingPlayerRoute = null
                showAuthGateDialog = false
            },
            containerColor = GlobeColors.SurfaceContainer,
            title = {
                Text(
                    tr("Sign In Required to Watch", "يجب تسجيل الدخول للمشاهدة"),
                    color = GlobeColors.ElectricCyan,
                    fontWeight = FontWeight.Black,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        tr("Create a free account (2 providers) or sign in to watch movies, series & live TV. Guests can browse posters only.", "أنشئ حساباً مجانياً (مزوّدان) أو سجّل الدخول لمشاهدة الأفلام والمسلسلات والبث المباشر. يمكن للزوار تصفح البوسترات فقط."),
                        color = GlobeColors.OnSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = gateUser,
                        onValueChange = { gateUser = it },
                        label = { Text(tr("Username", "اسم المستخدم")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = gatePass,
                        onValueChange = { gatePass = it },
                        label = { Text(tr("Password", "كلمة المرور")) },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    authUiState.error?.let { err ->
                        Text(err, color = GlobeColors.Error, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { settingsViewModel.loginOnline(gateUser, gatePass) },
                            enabled = !authUiState.isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (authUiState.isBusy) "..." else tr("Sign In", "تسجيل الدخول"), fontWeight = FontWeight.Black)
                        }
                        OutlinedButton(
                            onClick = { settingsViewModel.registerOnline(gateUser, gatePass) },
                            enabled = !authUiState.isBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(tr("Register Free", "إنشاء حساب مجاني"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        settingsViewModel.markAuthGateSeen()
                        pendingPlayerRoute = null
                        showAuthGateDialog = false
                    },
                ) {
                    Text(tr("Browse Posters Only", "تصفح البوسترات فقط"), color = GlobeColors.OnSurfaceVariant)
                }
            },
        )
    }

    if (showUpdateDialog) {
        MobileUpdateDialog(
            state = updateState,
            onDownload = updateViewModel::startDownload,
            onInstall = updateViewModel::installDownloadedApk,
            onDismiss = updateViewModel::dismissDialog,
        )
    }

    fun openDrawer() {
        scope.launch { drawerState.open() }
    }

    fun selectCategoryFromDrawer(tab: HomeTab) {
        homeViewModel.selectTab(tab)
        scope.launch { drawerState.close() }
        if (currentRoute != "home") {
            navController.navigate("home") {
                launchSingleTop = true
                popUpTo("home") { inclusive = false }
            }
        }
    }

    fun navigateFromDrawer(route: String) {
        scope.launch { drawerState.close() }
        navController.navigate(route) {
            launchSingleTop = true
            popUpTo("home") { saveState = true }
            restoreState = true
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = currentRoute in setOf("home", "discover", "favorites", "search", "playlists", "account", "settings"),
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = GlobeColors.SurfaceContainerLow,
                drawerContentColor = GlobeColors.OnSurface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 20.dp)) {
                    Text(
                        text = "GLOBE IPTV",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = GlobeColors.ElectricCyan,
                    )
                    Text(
                        text = tr("Dark Cinema • v${updateViewModel.installedVersionName}", "سينما داكنة • v${updateViewModel.installedVersionName}"),
                        style = MaterialTheme.typography.bodySmall,
                        color = GlobeColors.OnSurfaceVariant,
                    )
                }
                HorizontalDivider(color = GlobeColors.OutlineVariant)
                Spacer(Modifier.height(8.dp))

                data class DrawerNavEntry(
                    val tab: HomeTab,
                    val label: String,
                    val icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
                    val badgeText: String? = null,
                    val badgeAccent: Color = GlobeColors.ElectricCyan,
                )
                val categoryItems = listOf(
                    DrawerNavEntry(HomeTab.ALL, tr("Home", "الرئيسية"), icon = Icons.Rounded.SpaceDashboard),
                    DrawerNavEntry(HomeTab.MOVIES, tr("Movies", "أفلام"), icon = Icons.Rounded.LocalMovies),
                    DrawerNavEntry(HomeTab.TV_SERIES, tr("TV Series", "مسلسلات"), icon = Icons.Rounded.VideoLibrary),
                    DrawerNavEntry(HomeTab.ARABIC, tr("Arabic", "محتوى عربي"), badgeText = "ع", badgeAccent = Color(0xFF00E676)),
                    DrawerNavEntry(HomeTab.TURKISH, tr("Turkish", "تركي"), badgeText = "☪", badgeAccent = Color(0xFFFF5252)),
                    DrawerNavEntry(HomeTab.INDIAN, tr("Indian", "هندي"), badgeText = "IN", badgeAccent = Color(0xFFFFAB40)),
                    DrawerNavEntry(HomeTab.KOREAN_DRAMA, tr("K-Drama", "دراما كورية"), badgeText = "☯", badgeAccent = Color(0xFF40C4FF)),
                    DrawerNavEntry(HomeTab.KIDS_ANIMATION, tr("Kids", "أطفال وأنيميشن"), icon = Icons.Rounded.AutoAwesome),
                    DrawerNavEntry(HomeTab.CALENDAR, tr("Calendar", "جدول الحلقات"), badgeText = "📅", badgeAccent = GlobeColors.ElectricCyan),
                    DrawerNavEntry(HomeTab.TRAKT_LISTS, tr("Trakt Lists", "قوائم Trakt"), badgeText = "📋", badgeAccent = Color(0xFFED1C24)),
                    DrawerNavEntry(HomeTab.LIVE_TV, tr("Live TV", "بث مباشر"), icon = Icons.Rounded.Sensors),
                )
                categoryItems.forEach { entry ->
                    val selected = currentRoute == "home" && homeState.selectedTab == entry.tab
                    NavigationDrawerItem(
                        label = { Text(entry.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                        selected = selected,
                        onClick = { selectCategoryFromDrawer(entry.tab) },
                        icon = {
                            if (entry.badgeText != null) {
                                Box(
                                    modifier = Modifier.size(24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = entry.badgeText,
                                        fontSize = if (entry.badgeText.length == 1) 18.sp else 13.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            } else if (entry.icon != null) {
                                Icon(entry.icon, contentDescription = entry.label)
                            }
                        },
                        colors = NavigationDrawerItemDefaults.colors(
                            selectedContainerColor = GlobeColors.PrimaryContainer,
                            selectedIconColor = GlobeColors.ElectricCyan,
                            selectedTextColor = GlobeColors.ElectricCyan,
                            unselectedContainerColor = Color.Transparent,
                            unselectedIconColor = GlobeColors.OnSurfaceVariant,
                            unselectedTextColor = GlobeColors.OnSurface,
                        ),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    )
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = GlobeColors.OutlineVariant)
                Spacer(Modifier.height(8.dp))

                val utilityItems = listOf(
                    Triple("discover", tr("Discover", "استكشف"), Icons.Rounded.TravelExplore),
                    Triple("favorites", tr("Favorites", "المفضلة"), Icons.Rounded.Bookmark),
                    Triple("downloads", tr("Downloads", "التحميلات"), Icons.Rounded.CloudDownload),
                    Triple("playlists", tr("Playlists", "الاشتراكات"), Icons.Rounded.Subscriptions),
                    Triple("account", tr("Account", "الحساب"), Icons.Rounded.PersonPin),
                    Triple("settings", tr("Settings", "الإعدادات"), Icons.Rounded.Tune),
                )
                utilityItems.forEach { (route, label, icon) ->
                    val selected = currentRoute == route
                    NavigationDrawerItem(
                        label = { Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                        selected = selected,
                        onClick = { navigateFromDrawer(route) },
                        icon = { Icon(icon, contentDescription = label) },
                        colors = NavigationDrawerItemDefaults.colors(
                            selectedContainerColor = GlobeColors.PrimaryContainer,
                            selectedIconColor = GlobeColors.ElectricCyan,
                            selectedTextColor = GlobeColors.ElectricCyan,
                            unselectedContainerColor = Color.Transparent,
                            unselectedIconColor = GlobeColors.OnSurfaceVariant,
                            unselectedTextColor = GlobeColors.OnSurface,
                        ),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.height(24.dp))
                }
            }
        },
    ) {
        Scaffold(
            containerColor = GlobeColors.NearBlack,
            bottomBar = {
                if (castState.isConnected && !isPlayerRoute) {
                    Surface(
                        color = Color(0xF5111622),
                        tonalElevation = 8.dp,
                        shadowElevation = 12.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .clickable {
                                val target = castState.activeMediaRoute
                                if (!target.isNullOrBlank()) {
                                    navController.navigate(target) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                    ) {
                        Column {
                            // Subtle progress bar at top of Mini Bar
                            if (!castState.isLive && castState.durationMs > 0L) {
                                val prog = (castState.positionMs.toFloat() / castState.durationMs.toFloat()).coerceIn(0f, 1f)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .background(GlobeColors.SurfaceContainerHigh),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(prog)
                                            .background(GlobeColors.ElectricCyan),
                                    )
                                }
                            } else {
                                HorizontalDivider(color = GlobeColors.ElectricCyan.copy(alpha = 0.45f), thickness = 1.5.dp)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(GlobeColors.SurfaceContainerHigh),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (!castState.artworkUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = castState.artworkUrl,
                                            contentDescription = castState.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(
                                            Icons.Rounded.CastConnected,
                                            contentDescription = null,
                                            tint = GlobeColors.ElectricCyan,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = castState.title.ifBlank { tr("Casting to TV", "البث إلى التلفزيون") },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.CastConnected,
                                            contentDescription = null,
                                            tint = GlobeColors.ElectricCyan,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = tr("Playing on ${castState.deviceName}", "قيد التشغيل على ${castState.deviceName}"),
                                            color = GlobeColors.ElectricCyan,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { unifiedCastManager.togglePlayPause() },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(GlobeColors.ElectricCyan),
                                ) {
                                    Icon(
                                        imageVector = if (castState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (castState.isPlaying) tr("Pause", "إيقاف مؤقت") else tr("Play", "تشغيل"),
                                        tint = GlobeColors.OnPrimary,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch { unifiedCastManager.disconnectAndStop() }
                                    },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(GlobeColors.Error.copy(alpha = 0.22f)),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = tr("Stop Casting", "إيقاف البث"),
                                        tint = GlobeColors.Error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = "home",
                modifier = Modifier.padding(innerPadding),
            ) {
                composable("home") {
                    MobileHomeScreen(
                        viewModel = homeViewModel,
                        updateState = updateState,
                        onOpenMenu = ::openDrawer,
                        onOpenSearch = { navController.navigate("search") },
                        onOpenSettings = { navController.navigate("settings") },
                        onOpenUpdateDialog = updateViewModel::openUpdateDialog,
                        onOpenDetail = { id -> navController.navigate("detail/$id") },
                        onOpenDiscoveryDetail = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
                        onOpenPlayer = { id -> guardedNavigatePlayer("player/$id") },
                        onOpenPlaylists = { navController.navigate("playlists") },
                    )
                }
                composable("discover") {
                    MobileDiscoverScreen(
                        onOpenMenu = ::openDrawer,
                        onOpenDiscoveryDetail = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
                    )
                }
                composable("favorites") {
                    MobileFavoritesScreen(
                        onOpenMenu = ::openDrawer,
                        onOpenEntry = { id -> navController.navigate("detail/$id") },
                        onOpenDiscovery = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
                    )
                }
                composable("search") {
                    MobileSearchScreen(
                        onOpenDetail = { id -> navController.navigate("detail/$id") },
                        onOpenDiscoveryDetail = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
                    )
                }
                composable("playlists") {
                    MobilePlaylistsScreen()
                }
                composable("downloads") {
                    MobileDownloadsScreen(
                        onPlayLocal = { title, uri ->
                            guardedNavigatePlayer("player_url?title=${Uri.encode(title)}&url=${Uri.encode(uri)}")
                        },
                    )
                }
                composable("account") {
                    MobileAccountScreen()
                }
                composable("settings") {
                    MobileSettingsScreen(
                        updateViewModel = updateViewModel,
                    )
                }
                composable(
                    route = "detail/{entryId}",
                    arguments = listOf(navArgument("entryId") { type = NavType.LongType }),
                ) { entry ->
                    val id = entry.arguments?.getLong("entryId") ?: return@composable
                    MobileDetailScreen(
                        entryId = id,
                        discoveryId = null,
                        isAdminSignedIn = appSettings.isAdminSignedIn,
                        canWatchStreams = appSettings.canWatchStreams,
                        onRequireAuth = { showAuthGateDialog = true },
                        onPlayEntry = { playId -> guardedNavigatePlayer("player/$playId") },
                        onPlayDirectUrl = { title, url ->
                            guardedNavigatePlayer("player_url?title=${Uri.encode(title)}&url=${Uri.encode(url)}")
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
                    MobileDetailScreen(
                        entryId = null,
                        discoveryId = discId,
                        isAdminSignedIn = appSettings.isAdminSignedIn,
                        canWatchStreams = appSettings.canWatchStreams,
                        onRequireAuth = { showAuthGateDialog = true },
                        onPlayEntry = { playId -> guardedNavigatePlayer("player/$playId") },
                        onPlayDirectUrl = { title, url ->
                            guardedNavigatePlayer("player_url?title=${Uri.encode(title)}&url=${Uri.encode(url)}")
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
                    MobileTrailerScreen(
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
                    MobilePlayerScreen(entryId = id, directTitle = null, directUrl = null, onBack = { navController.popBackStack() })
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
                    MobilePlayerScreen(entryId = null, directTitle = title, directUrl = url, onBack = { navController.popBackStack() })
                }
            }
        }
    }
}

@Composable
private fun MobileHomeScreen(
    viewModel: HomeViewModel,
    updateState: UpdateState,
    onOpenMenu: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Full-bleed Hero Banner on ALL tab, or compact header on specific category tabs
            val featured = state.discovery.movies.firstOrNull() ?: state.discovery.series.firstOrNull()
            if (state.selectedTab == HomeTab.ALL && featured != null) {
                item {
                    MobileFullBleedHero(
                        item = featured,
                        onClick = { onOpenDiscoveryDetail(featured.id) },
                    )
                }
            } else {
                item {
                    Spacer(Modifier.height(74.dp))
                    Text(
                        text = tabs.firstOrNull { it.first == state.selectedTab }?.second
                            ?: when (state.selectedTab) {
                                HomeTab.LIVE_TV -> tr("Live TV", "بث مباشر")
                                HomeTab.CALENDAR -> tr("Calendar (My Shows)", "جدول الحلقات (مسلسلاتي)")
                                HomeTab.TRAKT_LISTS -> tr("Trakt Lists", "قوائم Trakt")
                                else -> "GLOBE IPTV"
                            },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = GlobeColors.ElectricCyan,
                        modifier = Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding),
                    )
                }
            }

            // Quick Category Pills
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = GlobeMetrics.MobilePagePadding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(tabs, key = { it.first.name }) { (tab, label) ->
                        val selected = state.selectedTab == tab
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.selectTab(tab) },
                            label = {
                                Text(
                                    text = label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = GlobeColors.ElectricCyan,
                                selectedLabelColor = GlobeColors.OnPrimary,
                                containerColor = GlobeColors.SurfaceContainer,
                                labelColor = GlobeColors.OnSurface,
                            ),
                        )
                    }
                }
            }

            if (state.discovery.isLoading && state.discovery.movies.isEmpty() && state.discovery.series.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = GlobeColors.ElectricCyan)
                            Spacer(Modifier.height(12.dp))
                            Text(tr("Loading Movies, Series, K-Drama & Kids...", "جارٍ تحميل الأفلام والمسلسلات والدراما الكورية والأطفال..."), color = GlobeColors.OnSurfaceVariant)
                        }
                    }
                }
            }

            // Popular Services Row (Netflix, Disney+, Prime Video, Apple TV+, Max, Hulu, Paramount+)
            if (state.selectedTab == HomeTab.ALL) {
                item {
                    MobilePopularServicesRow(
                        selectedService = state.selectedService,
                        onSelectService = viewModel::selectService,
                    )
                }
            }

            if (state.selectedService != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = GlobeMetrics.MobilePagePadding),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = tr("${state.selectedService!!.displayName} Catalog", "كتالوج ${state.selectedService!!.displayName}"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                            color = GlobeColors.ElectricCyan,
                        )
                        TextButton(onClick = { viewModel.selectService(null) }) {
                            Text(tr("Clear Filter", "إزالة الفلتر"), color = GlobeColors.OnSurfaceVariant)
                        }
                    }
                }
                if (state.isLoadingService) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = GlobeColors.ElectricCyan)
                        }
                    }
                } else if (state.serviceItems.isEmpty()) {
                    item {
                        Text(
                            text = tr("No titles found for ${state.selectedService!!.displayName} right now.", "لم يتم العثور على أعمال لـ ${state.selectedService!!.displayName} حالياً."),
                            color = GlobeColors.OnSurfaceVariant,
                            modifier = Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding),
                        )
                    }
                } else {
                    items(state.serviceItems.chunked(3)) { rowItems ->
                        Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                            MobileDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                        }
                    }
                }
            } else when (state.selectedTab) {
                HomeTab.ALL -> {
                    if (state.continueWatchingItems.isNotEmpty()) {
                        item(key = "continue_watching_row") {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                MobileContinueWatchingRow(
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
                    }
                    if (state.watchlistItems.isNotEmpty()) {
                        item(key = "watchlist_row") {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                MobileWatchlistRow(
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
                    }
                    if (state.recommendedForYou.isNotEmpty()) {
                        item(key = "trakt_recommended_row") {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                DiscoverySectionRow(
                                    title = tr("Recommended For You", "مقترح لك"),
                                    itemsList = state.recommendedForYou,
                                    onClick = { onOpenDiscoveryDetail(it.id) },
                                )
                            }
                        }
                    }
                    state.pinnedTraktRows.forEach { (listName, listItems) ->
                        item(key = "pinned_trakt_$listName") {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                DiscoverySectionRow(
                                    title = "📌 $listName",
                                    itemsList = listItems,
                                    onClick = { onOpenDiscoveryDetail(it.id) },
                                )
                            }
                        }
                    }
                    if (state.discovery.movies.isNotEmpty()) {
                        item {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                DiscoverySectionRow(
                                    title = tr("Movies", "أفلام"),
                                    itemsList = state.discovery.movies,
                                    onClick = { onOpenDiscoveryDetail(it.id) },
                                )
                            }
                        }
                    }
                    if (state.discovery.series.isNotEmpty()) {
                        item {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                DiscoverySectionRow(
                                    title = tr("TV Series", "مسلسلات"),
                                    itemsList = state.discovery.series,
                                    onClick = { onOpenDiscoveryDetail(it.id) },
                                )
                            }
                        }
                    }
                    if (state.discovery.arabic.isNotEmpty()) {
                        item {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                DiscoverySectionRow(
                                    title = tr("Arabic", "محتوى عربي"),
                                    itemsList = state.discovery.arabic,
                                    onClick = { onOpenDiscoveryDetail(it.id) },
                                )
                            }
                        }
                    }
                    if (state.discovery.koreanDrama.isNotEmpty()) {
                        item {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                DiscoverySectionRow(
                                    title = tr("K-Drama", "دراما كورية"),
                                    itemsList = state.discovery.koreanDrama,
                                    onClick = { onOpenDiscoveryDetail(it.id) },
                                )
                            }
                        }
                    }
                    if (state.discovery.indian.isNotEmpty()) {
                        item {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                DiscoverySectionRow(
                                    title = tr("Indian", "هندي"),
                                    itemsList = state.discovery.indian,
                                    onClick = { onOpenDiscoveryDetail(it.id) },
                                )
                            }
                        }
                    }
                    if (state.discovery.turkish.isNotEmpty()) {
                        item {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                DiscoverySectionRow(
                                    title = tr("Turkish", "تركي"),
                                    itemsList = state.discovery.turkish,
                                    onClick = { onOpenDiscoveryDetail(it.id) },
                                )
                            }
                        }
                    }
                    if (state.discovery.kidsAnimation.isNotEmpty()) {
                        item {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                DiscoverySectionRow(
                                    title = tr("Kids", "أطفال وأنيميشن"),
                                    itemsList = state.discovery.kidsAnimation,
                                    onClick = { onOpenDiscoveryDetail(it.id) },
                                )
                            }
                        }
                    }
                    if (state.moviesPreview.isNotEmpty()) {
                        item {
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                SectionRow(tr("My M3U Movies", "أفلام قوائم M3U"), state.moviesPreview, onClick = { onOpenDetail(it.id) })
                            }
                        }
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
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = GlobeMetrics.MobilePagePadding),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(subOptions, key = { it.first.name }) { (sub, label) ->
                                    val selected = state.selectedSubFilter == sub
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.selectSubFilter(sub) },
                                        label = { Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = GlobeColors.PrimaryContainer,
                                            selectedLabelColor = GlobeColors.ElectricCyan,
                                            containerColor = GlobeColors.SurfaceContainerLow,
                                            labelColor = GlobeColors.OnSurfaceVariant,
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    if (state.selectedSubFilter != CategorySubFilter.ALL && state.isLoadingSubFilter) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = GlobeColors.ElectricCyan)
                            }
                        }
                    } else {
                        val tabItems = if (state.selectedSubFilter != CategorySubFilter.ALL) {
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
                        val rows = tabItems.chunked(3)
                        itemsIndexed(rows) { rowIndex, rowItems ->
                            if (rowIndex >= rows.lastIndex - 2) {
                                LaunchedEffect(state.selectedTab, state.selectedSubFilter, rows.size) {
                                    viewModel.loadMoreForTab(state.selectedTab)
                                }
                            }
                            Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                MobileDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                            }
                        }
                    }
                    if (state.discovery.isLoadingMore) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = GlobeColors.ElectricCyan, modifier = Modifier.size(28.dp))
                            }
                        }
                    }
                }

                HomeTab.CALENDAR -> {
                    if (!state.isTraktConnected) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = GlobeMetrics.MobilePagePadding)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(GlobeColors.SurfaceContainer)
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(tr("Connect Trakt.tv", "ربط حساب Trakt.tv"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(
                                    tr("Link your Trakt account in Settings to see new and upcoming episodes for your shows (past 7 days + next 7 days).", "اربط حساب Trakt من الإعدادات لعرض الحلقات الجديدة والقادمة لمسلسلاتك (آخر 7 أيام والـ 7 أيام القادمة)."),
                                    color = GlobeColors.OnSurfaceVariant,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    } else if (state.isLoadingCalendar) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = GlobeColors.ElectricCyan)
                            }
                        }
                    } else if (state.calendarEpisodes.isEmpty()) {
                        item {
                            Text(
                                text = tr("No episodes airing in the past 7 days or next 7 days for your Trakt shows.", "لا توجد حلقات تُعرض خلال آخر 7 أيام أو الـ 7 أيام القادمة لمسلسلاتك على Trakt."),
                                color = GlobeColors.OnSurfaceVariant,
                                modifier = Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding),
                            )
                        }
                    } else {
                        items(state.calendarEpisodes, key = { "${it.discoveryId}_${it.season}_${it.episode}_${it.airDate}" }) { ep ->
                            val code = "S${ep.season.toString().padStart(2, '0')}E${ep.episode.toString().padStart(2, '0')}"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = GlobeMetrics.MobilePagePadding)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(GlobeColors.SurfaceContainer)
                                    .clickable { onOpenDiscoveryDetail(ep.discoveryId) }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AsyncImage(
                                    model = ep.posterUrl,
                                    contentDescription = ep.showTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(56.dp)
                                        .height(82.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(GlobeColors.SurfaceContainerHigh),
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(ep.showTitle, color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("$code · ${ep.episodeTitle.ifBlank { tr("Episode ${ep.episode}", "الحلقة ${ep.episode}") }}", color = GlobeColors.ElectricCyan, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${ep.airDate} · ${if (ep.isUpcoming) tr("Upcoming", "قادمة") else tr("Aired", "عُرضت")}",
                                        color = if (ep.isUpcoming) Color(0xFFF5C518) else Color(0xFF66BB6A),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = GlobeMetrics.MobilePagePadding),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = { viewModel.openTraktList(null) }) {
                                    Text(tr("← Back to Lists", "→ العودة إلى القوائم"), color = GlobeColors.ElectricCyan)
                                }
                                val isPinned = selList.listKey in state.pinnedTraktListKeys
                                OutlinedButton(onClick = { viewModel.togglePinTraktList(selList) }) {
                                    Text(if (isPinned) tr("✓ Pinned on Home", "✓ مثبّتة في الرئيسية") else tr("📌 Pin to Home (max 3)", "📌 تثبيت في الرئيسية (بحد أقصى 3)"))
                                }
                            }
                        }
                        item {
                            Text(
                                text = selList.name,
                                color = GlobeColors.OnSurface,
                                fontWeight = FontWeight.Black,
                                fontSize = 18.sp,
                                modifier = Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding),
                            )
                        }
                        if (state.isLoadingTraktLists) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = GlobeColors.ElectricCyan)
                                }
                            }
                        } else {
                            items(state.selectedTraktListItems.chunked(3)) { rowItems ->
                                Box(Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding)) {
                                    MobileDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                                }
                            }
                        }
                    } else if (state.isLoadingTraktLists) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = GlobeColors.ElectricCyan)
                            }
                        }
                    } else if (state.myTraktLists.isEmpty() && state.popularTraktLists.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = GlobeMetrics.MobilePagePadding)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(GlobeColors.SurfaceContainer)
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(tr("Trakt Lists", "قوائم Trakt"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(
                                    tr("Enter your Trakt Client ID (and optionally sign in) in Settings to browse your custom lists & popular global lists, and pin up to 3 on Home.", "سجّل الدخول بحساب Trakt في الإعدادات لتصفح قوائمك المخصصة والقوائم العالمية الشائعة، وتثبيت حتى 3 قوائم في الرئيسية."),
                                    color = GlobeColors.OnSurfaceVariant,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    } else {
                        if (state.myTraktLists.isNotEmpty()) {
                            item {
                                Text(
                                    tr("My Trakt Lists", "قوائمي على Trakt"),
                                    color = GlobeColors.ElectricCyan,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 15.sp,
                                    modifier = Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding),
                                )
                            }
                            items(state.myTraktLists, key = { "my_${it.listKey}" }) { list ->
                                val isPinned = list.listKey in state.pinnedTraktListKeys
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = GlobeMetrics.MobilePagePadding)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(GlobeColors.SurfaceContainer)
                                        .clickable { viewModel.openTraktList(list) }
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(list.name, color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text(tr("${list.itemCount} items", "${list.itemCount} عنصر"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                                    }
                                    OutlinedButton(onClick = { viewModel.togglePinTraktList(list) }) {
                                        Text(if (isPinned) tr("✓ Pinned", "✓ مثبّتة") else tr("📌 Pin", "📌 تثبيت"), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                        if (state.popularTraktLists.isNotEmpty()) {
                            item {
                                Text(
                                    tr("Popular Trakt Lists", "قوائم Trakt الشائعة"),
                                    color = GlobeColors.ElectricCyan,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 15.sp,
                                    modifier = Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding),
                                )
                            }
                            items(state.popularTraktLists, key = { "pop_${it.listKey}" }) { list ->
                                val isPinned = list.listKey in state.pinnedTraktListKeys
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = GlobeMetrics.MobilePagePadding)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(GlobeColors.SurfaceContainer)
                                        .clickable { viewModel.openTraktList(list) }
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(list.name, color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(tr("${list.itemCount} items · by ${list.ownerSlug}", "${list.itemCount} عنصر · بواسطة ${list.ownerSlug}"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(onClick = { viewModel.togglePinTraktList(list) }) {
                                        Text(if (isPinned) tr("✓ Pinned", "✓ مثبّتة") else tr("📌 Pin", "📌 تثبيت"), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                HomeTab.LIVE_TV -> {
                    if (state.livePreview.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer),
                                shape = RoundedCornerShape(GlobeMetrics.CardCornerRadius),
                                modifier = Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding),
                            ) {
                                Column(Modifier.padding(20.dp)) {
                                    Text(tr("No M3U Live Channels yet", "لا توجد قنوات بث مباشر M3U بعد"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        tr("Add your M3U / M3U8 subscription in Playlists to watch Live TV channels.", "أضف اشتراك M3U / M3U8 في قسم الاشتراكات لمشاهدة قنوات البث المباشر."),
                                        color = GlobeColors.OnSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Button(
                                        onClick = onOpenPlaylists,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = GlobeColors.ElectricCyan,
                                            contentColor = GlobeColors.OnPrimary,
                                        ),
                                    ) {
                                        Text(tr("Open Playlists", "فتح الاشتراكات"))
                                    }
                                }
                            }
                        }
                    } else {
                        items(state.livePreview, key = { it.id }) { channel ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = GlobeMetrics.MobilePagePadding)
                                    .clickable { onOpenPlayer(channel.id) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    AsyncImage(
                                        model = channel.logoUrl,
                                        contentDescription = channel.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(GlobeColors.SurfaceContainerHigh),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(channel.title, color = GlobeColors.OnSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(channel.groupName, color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                    }
                                    Text(tr("LIVE", "مباشر"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Translucent Top Overlay Bar (Burger Menu on left, Update / Settings / Search on right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onOpenMenu,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(GlobeColors.NearBlack.copy(alpha = 0.58f)),
            ) {
                Icon(Icons.Default.Menu, contentDescription = "Menu", tint = Color.White)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (updateState is UpdateState.UpdateAvailable || updateState is UpdateState.Downloading || updateState is UpdateState.ReadyToInstall) {
                    IconButton(
                        onClick = onOpenUpdateDialog,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF5C518)),
                    ) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = "Update", tint = Color(0xFF0A0A0F))
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(GlobeColors.NearBlack.copy(alpha = 0.58f)),
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color.White)
                }
                IconButton(
                    onClick = onOpenSearch,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(GlobeColors.NearBlack.copy(alpha = 0.58f)),
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Search", tint = Color.White)
                }
            }
        }
    }

    pendingRemoveCw?.let { cw ->
        val isSeriesCw = cw.contentType == ContentType.SERIES_EPISODE.name
        AlertDialog(
            onDismissRequest = { pendingRemoveCw = null },
            containerColor = GlobeColors.SurfaceContainerHigh,
            title = { Text(tr("Continue Watching", "متابعة المشاهدة"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        tr("Manage \"${cw.title}\" in Continue Watching:", "إدارة \"${cw.title}\" في متابعة المشاهدة:"),
                        color = GlobeColors.OnSurface,
                    )
                    Button(
                        onClick = {
                            viewModel.markContinueWatchingAsWatched(cw)
                            pendingRemoveCw = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlobeColors.ElectricCyan,
                            contentColor = GlobeColors.OnPrimary,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (isSeriesCw) tr("✓ Mark Series Watched", "✓ تحديد المسلسل كمشاهَد") else tr("✓ Mark Watched", "✓ تحديد كمشاهَد"), fontWeight = FontWeight.Bold)
                    }
                    if (state.isTraktConnected && isSeriesCw && !cw.imdbId.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = {
                                viewModel.removeFromContinueWatching(cw, dropOnTrakt = true)
                                pendingRemoveCw = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(tr("Remove & Drop on Trakt", "إزالة وإسقاط من Trakt"), color = Color(0xFFFF6B6B))
                        }
                    }
                    Button(
                        onClick = {
                            viewModel.removeFromContinueWatching(cw, dropOnTrakt = false)
                            pendingRemoveCw = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFE53935),
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(tr("Remove from Continue Watching", "إزالة من متابعة المشاهدة"))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingRemoveCw = null }) {
                    Text(tr("Cancel", "إلغاء"), color = GlobeColors.OnSurfaceVariant)
                }
            },
        )
    }
}

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MobileContinueWatchingRow(
    items: List<com.globeiptv.core.database.ContinueWatchingEntity>,
    onClick: (com.globeiptv.core.database.ContinueWatchingEntity) -> Unit,
    onLongClick: (com.globeiptv.core.database.ContinueWatchingEntity) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tr("Continue Watching", "متابعة المشاهدة"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                color = GlobeColors.ElectricCyan,
            )
            Text(
                text = tr("Hold to remove", "اضغط مطولاً للإزالة"),
                style = MaterialTheme.typography.labelSmall,
                color = GlobeColors.OnSurfaceVariant,
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { it.cwKey }) { item ->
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
                Box(
                    modifier = Modifier
                        .width(232.dp)
                        .height(132.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlobeColors.SurfaceContainer)
                        .border(
                            1.dp,
                            if (isUpNext) Color(0xFFF5C518).copy(alpha = 0.75f) else GlobeColors.OutlineVariant.copy(alpha = 0.45f),
                            RoundedCornerShape(14.dp),
                        )
                        .combinedClickable(
                            onClick = { onClick(item) },
                            onLongClick = { onLongClick(item) },
                        ),
                ) {
                    val imgUrl = item.backdropUrl ?: item.posterUrl
                    if (!imgUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = imgUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0x22000000), Color(0xCC0A0E17)),
                                ),
                            ),
                    )
                    if (epBadge != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isUpNext) Color(0xFFF5C518) else GlobeColors.ElectricCyan)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(epBadge, color = Color(0xFF0A0A0F), fontSize = 10.sp, fontWeight = FontWeight.Black)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0x99000000)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isUpNext) {
                            Text(
                                text = tr("Next episode ready", "الحلقة التالية جاهزة"),
                                color = Color(0xFFF5C518),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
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

@Composable
private fun MobileWatchlistRow(
    items: List<com.globeiptv.core.database.FavoriteItemEntity>,
    onClick: (com.globeiptv.core.database.FavoriteItemEntity) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = tr("My Watchlist", "قائمتي للمشاهدة"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            color = GlobeColors.OnSurface,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items, key = { it.favKey }) { fav ->
                Column(
                    modifier = Modifier
                        .width(114.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(GlobeColors.SurfaceContainer)
                        .clickable { onClick(fav) },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .background(GlobeColors.SurfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!fav.posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = fav.posterUrl,
                                contentDescription = fav.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(
                                text = fav.title.take(2).uppercase(),
                                color = GlobeColors.ElectricCyan,
                                fontWeight = FontWeight.Black,
                                fontSize = 20.sp,
                            )
                        }
                    }
                    Text(
                        text = fav.title,
                        color = GlobeColors.OnSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MobilePopularServicesRow(
    selectedService: StreamingService?,
    onSelectService: (StreamingService?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = tr("Popular Services", "المنصات الشهيرة"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = GlobeColors.OnSurface,
            modifier = Modifier.padding(horizontal = GlobeMetrics.MobilePagePadding),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = GlobeMetrics.MobilePagePadding),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(StreamingService.entries, key = { it.name }) { service ->
                val isSelected = selectedService == service
                Box(
                    modifier = Modifier
                        .width(126.dp)
                        .height(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) GlobeColors.ElectricCyan else Color.White)
                        .border(
                            width = if (isSelected) 2.dp else 0.dp,
                            color = if (isSelected) Color.White else Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .clickable { onSelectService(service) },
                    contentAlignment = Alignment.Center,
                ) {
                    StreamingServiceLogo(service = service, isSelected = isSelected)
                }
            }
        }
    }
}

@Composable
private fun MobileFullBleedHero(
    item: DiscoveryItem,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(380.dp)
            .background(GlobeColors.SurfaceContainer)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = item.backdropUrl ?: item.posterUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            GlobeColors.NearBlack.copy(alpha = 0.35f),
                            Color.Transparent,
                            GlobeColors.NearBlack.copy(alpha = 0.96f),
                        ),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = item.title,
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val metaLine = listOfNotNull(
                item.rating?.let { "IMDb ★ $it" },
                item.year?.toString(),
                item.genres.take(2).joinToString(" • ").takeIf { it.isNotBlank() },
            ).joinToString("  •  ")
            if (metaLine.isNotBlank()) {
                Text(metaLine, color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(2.dp))
            Button(
                onClick = onClick,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF0A0A0F),
                ),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp),
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(tr("Watch", "مشاهدة"), fontWeight = FontWeight.Black)
            }
        }
    }
}

@Composable
private fun MobileFeaturedHeroCard(
    item: DiscoveryItem,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(GlobeColors.SurfaceContainer)
            .border(1.dp, GlobeColors.OutlineVariant, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = item.backdropUrl ?: item.posterUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, GlobeColors.NearBlack.copy(alpha = 0.92f)),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp),
        ) {
            Text(
                text = tr("FEATURED", "مميز"),
                color = GlobeColors.ElectricCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
            )
            Text(
                text = item.title,
                color = GlobeColors.OnSurface,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val metaLine = listOfNotNull(
                item.year?.toString(),
                item.rating?.let { "★ $it" },
                item.genres.take(2).joinToString(" • ").takeIf { it.isNotBlank() },
            ).joinToString("  •  ")
            if (metaLine.isNotBlank()) {
                Text(metaLine, color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun DiscoverySectionRow(
    title: String,
    itemsList: List<DiscoveryItem>,
    onClick: (DiscoveryItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(itemsList, key = { it.id }) { item ->
                MobileDiscoveryPosterCard(
                    item = item,
                    modifier = Modifier.width(122.dp),
                    onClick = { onClick(item) },
                )
            }
        }
    }
}

@Composable
private fun MobileDiscoveryGridRow(
    rowItems: List<DiscoveryItem>,
    onClick: (DiscoveryItem) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        rowItems.forEach { item ->
            MobileDiscoveryPosterCard(
                item = item,
                modifier = Modifier.weight(1f),
                onClick = { onClick(item) },
            )
        }
        repeat(3 - rowItems.size) {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun MobileDiscoveryPosterCard(
    item: DiscoveryItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(GlobeMetrics.CardCornerRadius))
                .background(GlobeColors.SurfaceContainerHigh),
        ) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            item.rating?.let { r ->
                Text(
                    text = "★ $r",
                    color = GlobeColors.ElectricCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(GlobeColors.NearBlack.copy(alpha = 0.80f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = GlobeColors.OnSurface,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
        )
        item.year?.let { y ->
            Text(
                text = y.toString(),
                color = GlobeColors.OnSurfaceVariant,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun SectionRow(
    title: String,
    itemsList: List<MediaEntryEntity>,
    onClick: (MediaEntryEntity) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(itemsList, key = { it.id }) { entry ->
                Column(
                    modifier = Modifier
                        .width(120.dp)
                        .clickable { onClick(entry) },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(GlobeMetrics.CardCornerRadius))
                            .background(GlobeColors.SurfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            model = entry.logoUrl,
                            contentDescription = entry.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = entry.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = GlobeColors.OnSurface,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileSearchScreen(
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
            .background(GlobeColors.NearBlack)
            .padding(GlobeMetrics.MobilePagePadding),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = viewModel::onQueryChanged,
            label = { Text(tr("Search movies, series, K-Drama, or M3U...", "ابحث عن أفلام، مسلسلات، دراما كورية، أو قنوات M3U...")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        if (isSearchingOnline && onlineResults.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = GlobeColors.ElectricCyan)
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onlineResults.isNotEmpty()) {
                item {
                    Text(
                        tr("Movies & TV Series (${onlineResults.size})", "الأفلام والمسلسلات (${onlineResults.size})"),
                        color = GlobeColors.ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                items(onlineResults.chunked(3)) { rowItems ->
                    MobileDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                }
            }
            if (results.itemCount > 0) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("My M3U Subscriptions", "اشتراكاتي M3U"),
                        color = GlobeColors.ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                items(results.itemCount) { index ->
                    val item = results[index] ?: return@items
                    Card(
                        colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDetail(item.id) },
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(item.title, color = GlobeColors.OnSurface, fontWeight = FontWeight.SemiBold)
                            Text(item.groupName, color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (!isSearchingOnline && query.trim().length >= 2 && onlineResults.isEmpty() && results.itemCount == 0) {
                item {
                    Text(tr("No results found for \"$query\".", "لم يتم العثور على نتائج لـ \"$query\"."), color = GlobeColors.OnSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun MobileDiscoverScreen(
    onOpenMenu: () -> Unit,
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
            .background(GlobeColors.NearBlack)
            .padding(horizontal = GlobeMetrics.MobilePagePadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onOpenMenu) {
                    Icon(Icons.Default.Menu, contentDescription = "Menu", tint = GlobeColors.OnSurface)
                }
                Column {
                    Text(tr("Discover", "استكشف"), style = MaterialTheme.typography.titleLarge, color = GlobeColors.OnSurface, fontWeight = FontWeight.Black)
                    Text(tr("${state.items.size} titles loaded • Scroll for more", "تم تحميل ${state.items.size} عمل • مرّر للمزيد"), color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp)
                }
            }
            TextButton(onClick = viewModel::resetFilters) {
                Text(tr("Reset", "إعادة ضبط"), color = GlobeColors.ElectricCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Row 1: Type + Sort
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(DiscoverTypeFilter.entries) { t ->
                FilterChip(
                    selected = state.filter.type == t,
                    onClick = { viewModel.updateFilter { it.copy(type = t) } },
                    label = { Text(t.localizedLabel(LocalIsArabic.current), fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = GlobeColors.ElectricCyan,
                        selectedLabelColor = GlobeColors.OnPrimary,
                    ),
                )
            }
            items(DiscoverSortOption.entries) { s ->
                FilterChip(
                    selected = state.filter.sort == s,
                    onClick = { viewModel.updateFilter { it.copy(sort = s) } },
                    label = { Text("⇅ ${s.localizedLabel(LocalIsArabic.current)}", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = GlobeColors.PrimaryContainer,
                        selectedLabelColor = GlobeColors.ElectricCyan,
                    ),
                )
            }
        }

        // Row 2: Genre
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                FilterChip(
                    selected = state.filter.genre == null,
                    onClick = { viewModel.updateFilter { it.copy(genre = null) } },
                    label = { Text(tr("All Genres", "كل التصنيفات"), fontSize = 11.sp) },
                )
            }
            items(genres) { g ->
                FilterChip(
                    selected = state.filter.genre == g,
                    onClick = { viewModel.updateFilter { it.copy(genre = if (it.genre == g) null else g) } },
                    label = { Text(translateGenre(g, LocalIsArabic.current), fontSize = 11.sp) },
                )
            }
        }

        // Row 3: Year + Network
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                FilterChip(
                    selected = state.filter.year == null,
                    onClick = { viewModel.updateFilter { it.copy(year = null) } },
                    label = { Text(tr("All Years", "كل السنوات"), fontSize = 11.sp) },
                )
            }
            items(years) { y ->
                FilterChip(
                    selected = state.filter.year == y,
                    onClick = { viewModel.updateFilter { it.copy(year = if (it.year == y) null else y) } },
                    label = { Text(y.toString(), fontSize = 11.sp) },
                )
            }
            items(StreamingService.entries) { svc ->
                FilterChip(
                    selected = state.filter.network == svc,
                    onClick = { viewModel.updateFilter { it.copy(network = if (it.network == svc) null else svc) } },
                    label = { Text(svc.displayName, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFFE50914),
                        selectedLabelColor = Color.White,
                    ),
                )
            }
        }

        if (state.isLoading && state.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = GlobeColors.ElectricCyan)
            }
        } else if (state.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(state.error ?: tr("No titles match these filters.", "لا توجد أعمال تطابق هذه الفلاتر."), color = GlobeColors.OnSurfaceVariant)
                    Button(onClick = viewModel::resetFilters) { Text(tr("Reset Filters", "إعادة ضبط الفلاتر")) }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                gridItemsIndexed(state.items, key = { idx, item -> "${item.id}_$idx" }) { index, item ->
                    if (index >= state.items.lastIndex - 6 && state.hasMore && !state.isLoadingMore) {
                        LaunchedEffect(state.items.size) {
                            viewModel.loadNextPage()
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDiscoveryDetail(item.id) },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(GlobeColors.SurfaceContainerHigh),
                        ) {
                            AsyncImage(
                                model = item.posterUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            item.rating?.let { r ->
                                Text(
                                    text = "★ %.1f".format(r),
                                    color = Color(0xFFF5C518),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .padding(horizontal = 5.dp, vertical = 2.dp),
                                )
                            }
                            item.year?.let { y ->
                                Text(
                                    text = y.toString(),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Text(
                            text = item.title,
                            color = GlobeColors.OnSurface,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (state.isLoadingMore) {
                    item(span = { GridItemSpan(3) }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = GlobeColors.ElectricCyan, modifier = Modifier.size(28.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileDetailScreen(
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
    downloadsViewModel: com.globeiptv.feature.player.DownloadsViewModel = hiltViewModel(),
) {
    val isArabic = LocalIsArabic.current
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
    var showSourcesScreen by rememberSaveable(entryId, discoveryId) { mutableStateOf(false) }

    BackHandler(enabled = showSourcesScreen) {
        viewModel.cancelScraperSources()
        showSourcesScreen = false
    }

    if (showSourcesScreen) {
        MobileSourcesScreen(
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
                            backdropUrl = backdropUrl ?: posterUrl,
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
                        artworkUrl = backdropUrl ?: posterUrl,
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
            onDownloadCandidate = { candidate ->
                val isSeriesDl = state.discoveryItem?.contentType == ContentType.SERIES_EPISODE ||
                    state.metadata?.contentType == ContentType.SERIES_EPISODE
                val dlTitle = if (isSeriesDl) {
                    "$title - S${state.selectedSeason.toString().padStart(2, '0')}E${state.selectedEpisode.toString().padStart(2, '0')}"
                } else {
                    title
                }
                val result = downloadsViewModel.startDownload(
                    title = dlTitle,
                    streamUrl = candidate.streamUrl,
                    headers = candidate.headers,
                    posterUrl = posterUrl,
                )
                if (result.contains("Ultra", ignoreCase = true)) {
                    "🔒 $result"
                } else {
                    trLang(isArabic, "⬇ Download started — check Downloads in the menu", "⬇ بدأ التحميل — راجع قسم التحميلات في القائمة")
                }
            },
        )
        return
    }

    fun openTrailer() {
        onPlayTrailer(state.metadata?.trailerYoutubeId, "$title ${state.metadata?.year ?: ""}".trim())
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack)
            .padding(GlobeMetrics.MobilePagePadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AsyncImage(
                    model = posterUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(120.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(GlobeColors.SurfaceContainerHigh),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = GlobeColors.OnSurface,
                    )
                    val ratingVal = state.metadata?.imdbRating ?: state.metadata?.rating
                    if (ratingVal != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "IMDb ★ $ratingVal",
                                color = Color(0xFF0A0A0F),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFFF5C518))
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                    val metaSummary = listOfNotNull(
                        state.metadata?.year?.toString(),
                        state.metadata?.runtime,
                    ).joinToString("  •  ")
                    if (metaSummary.isNotBlank()) {
                        Text(metaSummary, color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!state.metadata?.genres.isNullOrEmpty()) {
                        Text(
                            text = state.metadata!!.genres.joinToString(" • "),
                            color = GlobeColors.ElectricCyan,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        item {
            val synopsis = state.metadata?.synopsisAr ?: state.metadata?.synopsisEn
            if (!synopsis.isNullOrBlank()) {
                Text(synopsis, color = GlobeColors.OnSurfaceVariant)
            }
            state.metadata?.director?.takeIf { it.isNotBlank() }?.let { dir ->
                Spacer(Modifier.height(6.dp))
                Text(tr("Director: $dir", "المخرج: $dir"), color = GlobeColors.OnSurface, style = MaterialTheme.typography.bodySmall)
            }
            if (!state.metadata?.cast.isNullOrEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(tr("Cast: ${state.metadata!!.cast.joinToString(", ")}", "طاقم التمثيل: ${state.metadata!!.cast.joinToString("، ")}"), color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            state.metadata?.awards?.takeIf { it.isNotBlank() }?.let { awards ->
                Spacer(Modifier.height(4.dp))
                Text(tr("Awards: $awards", "الجوائز: $awards"), color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
            }
        }
        // Real Season Tabs & Episodes Picker for Series & K-Drama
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
            val maxEp = state.metadata?.seasonEpisodeCounts?.get(state.selectedSeason)?.takeIf { it > 0 }
                ?: state.seasonEpisodes.maxOfOrNull { it.episodeNumber }
            if (realSeasons.isNotEmpty()) {
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items(realSeasons, key = { "season_tab_$it" }) { seasonNum ->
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
                                colors = ButtonDefaults.buttonColors(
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
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = tabLabel,
                                    fontWeight = if (isSelected || seasonWatched) FontWeight.Black else FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }
                item {
                    val sInfo = state.selectedSeasonInfo
                        ?: state.metadata?.seasons?.firstOrNull { it.seasonNumber == state.selectedSeason }
                    val isSelectedSeasonWatched = viewModel.isSeasonWatched(state.selectedSeason)
                    val (sWatched, sTotal) = viewModel.seasonWatchedStats(state.selectedSeason)
                    val epTotal = maxOf(sTotal, sInfo?.episodeCount ?: 0, state.seasonEpisodes.size)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = if (isSelectedSeasonWatched) Color(0xFF4CAF50) else GlobeColors.OutlineVariant,
                                shape = RoundedCornerShape(12.dp),
                            ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                sInfo?.posterUrl?.let { sPoster ->
                                    AsyncImage(
                                        model = sPoster,
                                        contentDescription = sInfo.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .width(56.dp)
                                            .height(84.dp)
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
                                        color = GlobeColors.OnSurface,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        sInfo?.airDate?.takeIf { it.isNotBlank() }?.let { airDate ->
                                            Text(
                                                text = "📅 $airDate",
                                                color = GlobeColors.OnSurfaceVariant,
                                                fontSize = 11.sp,
                                            )
                                        }
                                        if (epTotal > 0) {
                                            Text(
                                                text = tr("$epTotal Episodes", "$epTotal حلقة"),
                                                color = GlobeColors.OnSurfaceVariant,
                                                fontSize = 11.sp,
                                            )
                                        }
                                        sInfo?.rating?.let { r ->
                                            Text(
                                                text = "★ $r",
                                                color = Color(0xFFF5C518),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                    if (epTotal > 0) {
                                        Text(
                                            text = if (isSelectedSeasonWatched) {
                                                tr("✓ Season ${state.selectedSeason} Completed ($epTotal/$epTotal)", "✓ اكتمل الموسم ${state.selectedSeason} ($epTotal/$epTotal)")
                                            } else {
                                                tr("Watched: $sWatched / $epTotal episodes", "تمت مشاهدة: $sWatched / $epTotal حلقة")
                                            },
                                            color = if (isSelectedSeasonWatched) Color(0xFF66BB6A) else GlobeColors.ElectricCyan,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    sInfo?.overview?.takeIf { it.isNotBlank() }?.let { ov ->
                                        Text(
                                            text = ov,
                                            color = GlobeColors.OnSurfaceVariant,
                                            fontSize = 12.sp,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isSelectedSeasonWatched) Color(0x334CAF50) else GlobeColors.SurfaceContainerHigh,
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (isSelectedSeasonWatched) Color(0xFF4CAF50) else GlobeColors.ElectricCyan,
                                            shape = RoundedCornerShape(8.dp),
                                        )
                                        .clickable { viewModel.toggleSeasonWatched(state.selectedSeason) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = if (isSelectedSeasonWatched) {
                                            tr("✓ Season ${state.selectedSeason} Watched", "✓ تمت مشاهدة الموسم ${state.selectedSeason}")
                                        } else {
                                            tr("Mark Season ${state.selectedSeason} Watched", "تحديد الموسم ${state.selectedSeason} كمشاهَد")
                                        },
                                        color = if (isSelectedSeasonWatched) Color(0xFF66BB6A) else GlobeColors.ElectricCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (state.isLoadingMetadata) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = GlobeColors.ElectricCyan)
                        Text(tr("Loading seasons...", "جارٍ تحميل المواسم..."), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                    }
                }
            }
            if (state.isLoadingSeasonEpisodes) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = GlobeColors.ElectricCyan)
                        Text(tr("Loading Season ${state.selectedSeason} episodes...", "جارٍ تحميل حلقات الموسم ${state.selectedSeason}..."), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                    }
                }
            } else if (state.seasonEpisodes.isNotEmpty()) {
                item {
                    Text(
                        text = tr("Episodes — Season ${state.selectedSeason} (${state.seasonEpisodes.size})", "الحلقات — الموسم ${state.selectedSeason} (${state.seasonEpisodes.size})"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = GlobeColors.OnSurface,
                    )
                }
                items(state.seasonEpisodes, key = { "s${it.seasonNumber}_e${it.episodeNumber}" }) { ep ->
                    val epWatchedKey = viewModel.episodeWatchedKey(ep.seasonNumber, ep.episodeNumber)
                    val isEpWatched = epWatchedKey != null && epWatchedKey in state.watchedEpisodeKeys
                    val isSelectedEp = ep.episodeNumber == state.selectedEpisode
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelectedEp) GlobeColors.PrimaryContainer else GlobeColors.SurfaceContainer,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isSelectedEp) 1.5.dp else 0.dp,
                                color = if (isSelectedEp) GlobeColors.ElectricCyan else Color.Transparent,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable {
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
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(126.dp)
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
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.Black.copy(alpha = 0.78f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text("E${ep.episodeNumber}", color = GlobeColors.ElectricCyan, fontSize = 10.sp, fontWeight = FontWeight.Black)
                                }
                                if (isEpWatched) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xDD1B5E20))
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                    ) {
                                        Text("✓", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                                    }
                                }
                                ep.runtimeMinutes?.let { mins ->
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color.Black.copy(alpha = 0.78f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    ) {
                                        Text(tr("${mins}m", "${mins} د"), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = "${ep.episodeNumber}. ${ep.name}",
                                    color = if (isSelectedEp) GlobeColors.ElectricCyan else GlobeColors.OnSurface,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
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
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = ep.airDate.orEmpty(),
                                        color = GlobeColors.OnSurfaceVariant,
                                        fontSize = 10.sp,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                if (isEpWatched) Color(0x334CAF50) else GlobeColors.SurfaceContainerHigh,
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (isEpWatched) Color(0xFF4CAF50) else GlobeColors.OutlineVariant,
                                                shape = RoundedCornerShape(6.dp),
                                            )
                                            .clickable {
                                                viewModel.toggleEpisodeWatched(ep.seasonNumber, ep.episodeNumber)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            text = if (isEpWatched) tr("✓ Watched", "✓ مشاهَدة") else tr("Mark Watched", "تحديد كمشاهَدة"),
                                            color = if (isEpWatched) Color(0xFF66BB6A) else GlobeColors.ElectricCyan,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (maxEp != null && maxEp > 0) {
                item {
                    Text(
                        text = tr("Episodes — Season ${state.selectedSeason} ($maxEp)", "الحلقات — الموسم ${state.selectedSeason} ($maxEp)"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = GlobeColors.OnSurface,
                    )
                }
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items((1..maxEp).toList(), key = { "ep_chip_s${state.selectedSeason}_e$it" }) { epNum ->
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
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isSelectedEp) GlobeColors.ElectricCyan else GlobeColors.SurfaceContainerHigh,
                                    contentColor = if (isSelectedEp) GlobeColors.OnPrimary else GlobeColors.OnSurface,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "E$epNum",
                                    fontWeight = if (isSelectedEp) FontWeight.Black else FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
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
                                viewModel.resolveScraperSourcesIfNeeded()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlobeColors.ElectricCyan,
                            contentColor = GlobeColors.OnPrimary,
                        ),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(tr("Watch", "مشاهدة"), fontWeight = FontWeight.Bold)
                    }
                }
                item {
                    Button(
                        onClick = ::openTrailer,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE50914), contentColor = Color.White),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(tr("Trailer", "الإعلان"))
                    }
                }
                item {
                    OutlinedButton(onClick = viewModel::toggleFavorite) {
                        Icon(
                            imageVector = if (state.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (state.isFavorite) Color(0xFFFF4D6D) else GlobeColors.ElectricCyan,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (state.isFavorite) tr("Saved", "محفوظ") else tr("Favorite", "المفضلة"), color = GlobeColors.OnSurface)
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
                    OutlinedButton(onClick = viewModel::toggleWatched) {
                        Text(
                            text = watchedLabel,
                            color = if (state.isWatched) Color(0xFF66BB6A) else GlobeColors.OnSurface,
                            fontWeight = if (state.isWatched) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
                if (state.isTraktConnected) {
                    item {
                        var showRateDialog by remember { mutableStateOf(false) }
                        OutlinedButton(onClick = { showRateDialog = true }) {
                            Text(
                                text = state.lastSubmittedRating?.let { "★ $it/10" } ?: tr("★ Rate", "★ تقييم"),
                                color = Color(0xFFF5C518),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        if (showRateDialog) {
                            AlertDialog(
                                onDismissRequest = { showRateDialog = false },
                                containerColor = GlobeColors.SurfaceContainerHigh,
                                title = { Text(tr("Rate on Trakt.tv", "التقييم على Trakt.tv"), color = Color(0xFFF5C518), fontWeight = FontWeight.Bold) },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(title, color = GlobeColors.OnSurface, fontWeight = FontWeight.SemiBold)
                                        (1..10).chunked(5).forEach { rowScores ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                rowScores.forEach { score ->
                                                    Button(
                                                        onClick = {
                                                            viewModel.rateCurrentItem(score)
                                                            showRateDialog = false
                                                        },
                                                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 6.dp),
                                                        modifier = Modifier.weight(1f),
                                                    ) {
                                                        Text("$score", fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                confirmButton = {},
                                dismissButton = {
                                    TextButton(onClick = { showRateDialog = false }) {
                                        Text(tr("Cancel", "إلغاء"), color = GlobeColors.OnSurfaceVariant)
                                    }
                                },
                            )
                        }
                    }
                }
            }
            val postWatchPrompt by viewModel.pendingPostWatchRating.collectAsStateWithLifecycle()
            postWatchPrompt?.let { prompt ->
                AlertDialog(
                    onDismissRequest = viewModel::dismissPostWatchRating,
                    containerColor = GlobeColors.SurfaceContainerHigh,
                    title = { Text(tr("How was it? ★", "ما رأيك؟ ★"), color = Color(0xFFF5C518), fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(tr("Rate \"${prompt.title}\" on Trakt.tv (1–10):", "قيّم \"${prompt.title}\" على Trakt.tv (1–10):"), color = GlobeColors.OnSurface)
                            (1..10).chunked(5).forEach { rowScores ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rowScores.forEach { score ->
                                        Button(
                                            onClick = { viewModel.ratePromptItem(prompt, score) },
                                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 6.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text("$score", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = viewModel::dismissPostWatchRating) {
                            Text(tr("Skip", "تخطي"), color = GlobeColors.OnSurfaceVariant)
                        }
                    },
                )
            }
        }
        // Casting Section (Directors, Writers, Actors)
        val castMembers = state.metadata?.castMembers.orEmpty()
        if (castMembers.isNotEmpty()) {
            item {
                MobileCastingRow(castMembers)
            }
        }
        // Franchise / Collection Section (Other Movies in the Same Series)
        if (state.franchiseItems.isNotEmpty()) {
            item {
                DiscoverySectionRow(
                    title = tr("More in this Series", "المزيد في هذه السلسلة"),
                    itemsList = state.franchiseItems,
                    onClick = { onOpenDiscoveryDetail(it.id) },
                )
            }
        }
        // More Like This Section (Same Genre & Similar Titles)
        if (state.similarItems.isNotEmpty()) {
            item {
                DiscoverySectionRow(
                    title = tr("More Like This", "أعمال مشابهة"),
                    itemsList = state.similarItems,
                    onClick = { onOpenDiscoveryDetail(it.id) },
                )
            }
        }
    }
}

@Composable
private fun MobileSourcesScreen(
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
    onDownloadCandidate: (com.globeiptv.core.model.StreamCandidate) -> String = { "" },
) {
    var downloadToast by remember { mutableStateOf<String?>(null) }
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
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xCC090B0E),
                            Color(0xE6090B0E),
                            Color(0xFA090B0E),
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top bar matching clean Sources screen (Back + Count Badge + Title + Refresh + Settings)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.5.dp, GlobeColors.ElectricCyan, RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = candidates.size.toString(),
                            color = GlobeColors.ElectricCyan,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Column(Modifier.width(150.dp)) {
                        Text(
                            text = title,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isSeries) {
                            Text(
                                text = tr("Season $selectedSeason • Episode $selectedEpisode", "الموسم $selectedSeason • الحلقة $selectedEpisode"),
                                color = GlobeColors.ElectricCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh Sources", tint = Color.White)
                    }
                    if (isAdminSignedIn) {
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Default.Settings, contentDescription = "Providers Settings", tint = Color.White)
                        }
                    }
                }
            }

            if (isLoading) {
                LinearProgressIndicator(
                    color = GlobeColors.ElectricCyan,
                    trackColor = GlobeColors.SurfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                )
            }
            downloadToast?.let { msg ->
                Text(
                    text = msg,
                    color = GlobeColors.ElectricCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(GlobeColors.PrimaryContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                itemsIndexed(candidates) { index, candidate ->
                    val badge = remember(candidate) { com.globeiptv.core.model.StreamSourceRanker.analyze(candidate) }
                    val qualityColor = when (badge.qualityBadge) {
                        "4K" -> Color(0xFFF5C518)
                        "1080p" -> GlobeColors.ElectricCyan
                        "720p" -> Color(0xFF4CAF50)
                        else -> Color(0xFF90CAF9)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xCC181B22))
                            .clickable { onSelectCandidate(index, candidate) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(qualityColor.copy(alpha = 0.2f))
                                    .border(1.dp, qualityColor, RoundedCornerShape(5.dp))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(badge.qualityBadge, color = qualityColor, fontSize = 11.sp, fontWeight = FontWeight.Black)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(GlobeColors.SurfaceContainerHigh)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(badge.protocolBadge, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(if (badge.isArabicSubbed) Color(0x334CAF50) else Color(0x337C8AA6))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = badge.languageBadge,
                                    color = if (badge.isArabicSubbed) Color(0xFF81C784) else Color(0xFFB0BEC5),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = candidate.sourceName,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    downloadToast = onDownloadCandidate(candidate)
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = "Download for offline",
                                    tint = GlobeColors.ElectricCyan,
                                )
                            }
                        }
                    }
                }

                if (isLoading) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 2.6.dp,
                                color = GlobeColors.ElectricCyan,
                            )
                        }
                    }
                }

                if (!isLoading && candidates.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xCC181B22))
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(tr("No playable sources found", "لم يتم العثور على مصادر تشغيل متاحة"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            if (statusNotes.isNotEmpty()) {
                                statusNotes.take(5).forEach { note ->
                                    Text(note, color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onRefresh,
                                    colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                                ) {
                                    Text(tr("Retry", "إعادة المحاولة"), fontWeight = FontWeight.Bold)
                                }
                                if (isAdminSignedIn) {
                                    OutlinedButton(onClick = onOpenSettings) {
                                        Text(tr("Provider Lab", "مختبر المزوّدين"), color = GlobeColors.ElectricCyan)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileCastingRow(members: List<CastMember>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Casting", "طاقم التمثيل"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(members, key = { "${it.name}_${it.role}" }) { member ->
                Column(
                    modifier = Modifier.width(86.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(GlobeColors.SurfaceContainerHigh)
                            .border(1.dp, GlobeColors.OutlineVariant, CircleShape),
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
                            Text(initials, color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Black, fontSize = 18.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = member.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = GlobeColors.OnSurface,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = member.role,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (member.role == "Director") GlobeColors.ElectricCyan else GlobeColors.OnSurfaceVariant,
                        fontSize = 10.sp,
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MobilePlayerScreen(
    entryId: Long?,
    directTitle: String?,
    directUrl: String?,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    LaunchedEffect(entryId, directUrl) {
        if (entryId != null) {
            viewModel.setActiveMediaRoute("player/$entryId")
            viewModel.playEntry(entryId)
        } else if (!directUrl.isNullOrBlank()) {
            viewModel.setActiveMediaRoute("player_url?title=${Uri.encode(directTitle.orEmpty())}&url=${Uri.encode(directUrl)}")
            viewModel.playDirectUrl(title = directTitle.orEmpty(), streamUrl = directUrl)
        }
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.saveProgressAndStop() }
    }
    val context = LocalContext.current
    val state by viewModel.playbackState.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
    val subFractionalSize = when (appSettings.subtitleSize) {
        SubtitleSizeOption.SMALL -> 0.044f
        SubtitleSizeOption.MEDIUM -> 0.058f
        SubtitleSizeOption.LARGE -> 0.072f
        SubtitleSizeOption.EXTRA_LARGE -> 0.088f
    }
    val subColorArgb = appSettings.subtitleColor.argb
    val chromecastDevices by viewModel.chromecastDevices.collectAsStateWithLifecycle()
    val castDevices by viewModel.castDevices.collectAsStateWithLifecycle()
    val dlnaDevices by viewModel.dlnaDevices.collectAsStateWithLifecycle()
    val isDlnaDiscovering by viewModel.isDlnaDiscovering.collectAsStateWithLifecycle()
    val dlnaState by viewModel.unifiedCastState.collectAsStateWithLifecycle()
    val castStatus by viewModel.castStatus.collectAsStateWithLifecycle()
    val artworkUrl by viewModel.artworkUrl.collectAsStateWithLifecycle()
    val nextEpisodeContext by viewModel.nextEpisodeContext.collectAsStateWithLifecycle()
    val isLoadingNextEpisode by viewModel.isLoadingNextEpisode.collectAsStateWithLifecycle()
    val nextEpisodeError by viewModel.nextEpisodeError.collectAsStateWithLifecycle()
    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var aspectMode by remember { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var showTracksDialog by remember { mutableStateOf(false) }
    var showCastDialog by remember { mutableStateOf(false) }
    var showSourcesDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var manualTvIp by remember { mutableStateOf("") }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    LaunchedEffect(playerViewRef, aspectMode) {
        playerViewRef?.resizeMode = aspectMode
    }
    LaunchedEffect(playerViewRef, subFractionalSize, subColorArgb) {
        playerViewRef?.subtitleView?.apply {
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
    LaunchedEffect(showCastDialog, appSettings.canUseCast, dlnaState.isConnected) {
        if (showCastDialog && (appSettings.canUseCast || dlnaState.isConnected)) {
            viewModel.startCastDiscovery()
        } else {
            viewModel.stopCastDiscovery()
        }
    }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableStateOf(0L) }
    var controlsTouchSeq by remember { mutableStateOf(0) }
    val seekStepMs = (appSettings.seekStepSeconds.coerceIn(5, 60)) * 1000L
    val subtitleFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "External Subtitle.srt"
            viewModel.loadExternalSubtitle(uri, fileName)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            viewModel.refreshPosition()
            delay(150L)
        }
    }

    val isEffectivelyPlaying = state.isPlaying || state.playWhenReady
    val anyDialogOpen = showTracksDialog || showCastDialog || showSourcesDialog || showQualityDialog
    LaunchedEffect(showControls, isEffectivelyPlaying, isLocked, isScrubbing, anyDialogOpen, controlsTouchSeq) {
        if (showControls && isEffectivelyPlaying && !isLocked && !isScrubbing && !anyDialogOpen) {
            delay(3500L)
            showControls = false
        }
    }

    fun formatMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    if (showSourcesDialog) {
        AlertDialog(
            onDismissRequest = { showSourcesDialog = false },
            containerColor = GlobeColors.SurfaceContainer,
            title = {
                Text(
                    tr("Switch Source (${state.availableSources.size})", "تبديل المصدر (${state.availableSources.size})"),
                    color = GlobeColors.OnSurface,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(state.availableSources) { idx, candidate ->
                        val isActive = idx == state.activeSourceIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isActive) GlobeColors.PrimaryContainer else GlobeColors.SurfaceContainerHigh)
                                .border(
                                    width = if (isActive) 1.5.dp else 0.dp,
                                    color = if (isActive) GlobeColors.ElectricCyan else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable {
                                    viewModel.switchSource(idx)
                                    showSourcesDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "${candidate.qualityLabel} • ${candidate.sourceName}",
                                    color = if (isActive) GlobeColors.ElectricCyan else GlobeColors.OnSurface,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (candidate.isDirectM3u) tr("M3U Direct", "رابط M3U مباشر") else tr("Server #${idx + 1}", "سيرفر #${idx + 1}"),
                                    color = GlobeColors.OnSurfaceVariant,
                                    fontSize = 11.sp,
                                )
                            }
                            if (isActive) {
                                Text(tr("● Active", "● نشط"), color = GlobeColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSourcesDialog = false }) {
                    Text(tr("Close", "إغلاق"), color = GlobeColors.ElectricCyan)
                }
            },
        )
    }

    if (showQualityDialog) {
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            containerColor = GlobeColors.SurfaceContainer,
            title = { Text(tr("Video Quality", "جودة الفيديو"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.videoQualities.forEach { q ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (q.isSelected) GlobeColors.PrimaryContainer else GlobeColors.SurfaceContainerHigh)
                                .clickable {
                                    viewModel.selectVideoQuality(q.maxHeight)
                                    showQualityDialog = false
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = q.label,
                                color = if (q.isSelected) GlobeColors.ElectricCyan else GlobeColors.OnSurface,
                                fontWeight = if (q.isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 14.sp,
                            )
                            if (q.isSelected) {
                                Text("✓", color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityDialog = false }) {
                    Text(tr("Close", "إغلاق"), color = GlobeColors.ElectricCyan)
                }
            },
        )
    }

    if (showTracksDialog) {
        AlertDialog(
            onDismissRequest = { showTracksDialog = false },
            containerColor = GlobeColors.SurfaceContainer,
            title = { Text(tr("Audio & Subtitles", "الصوت والترجمة"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Text(tr("Audio Tracks", "مسارات الصوت"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold) }
                    if (state.audioTracks.isEmpty()) {
                        item { Text(tr("Default Audio", "الصوت الافتراضي"), color = GlobeColors.OnSurfaceVariant) }
                    } else {
                        items(state.audioTracks) { track ->
                            TextButton(onClick = { viewModel.selectTrack(track); showTracksDialog = false }) {
                                Text(
                                    text = if (track.isSelected) "✓ ${track.label}" else track.label,
                                    color = if (track.isSelected) GlobeColors.ElectricCyan else GlobeColors.OnSurface,
                                )
                            }
                        }
                    }
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text(tr("Subtitles", "الترجمة"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold)
                    }
                    item {
                        Text(tr("Font Size", "حجم الخط"), color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(SubtitleSizeOption.entries) { sz ->
                                val selected = appSettings.subtitleSize == sz
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.setSubtitleSize(sz) },
                                    label = { Text(sz.localizedLabel(LocalIsArabic.current), fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = GlobeColors.ElectricCyan,
                                        selectedLabelColor = GlobeColors.OnPrimary,
                                    ),
                                )
                            }
                        }
                    }
                    item {
                        Text(tr("Font Color", "لون الخط"), color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SubtitleColorOption.entries.forEach { col ->
                                val selected = appSettings.subtitleColor == col
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.setSubtitleColor(col) },
                                    label = { Text(col.localizedLabel(LocalIsArabic.current), fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(col.argb),
                                        selectedLabelColor = Color.Black,
                                    ),
                                )
                            }
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = {
                                showTracksDialog = false
                                subtitleFilePicker.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*"))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(tr("Load .SRT / .VTT Subtitle File", "تحميل ملف ترجمة .SRT / .VTT"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold)
                        }
                    }
                    state.subtitleStatus?.let { st ->
                        item {
                            Text(st, color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    state.externalSubtitleLabel?.let { extLabel ->
                        item {
                            Text(tr("Active: ✓ $extLabel", "نشطة: ✓ $extLabel"), color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                        }
                        item {
                            val offsetText = String.format(java.util.Locale.US, "%+.1fs", state.subtitleOffsetMs / 1000.0)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    tr("Subtitle Sync Timing: $offsetText", "مزامنة توقيت الترجمة: $offsetText"),
                                    color = GlobeColors.OnSurface,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedButton(onClick = { viewModel.adjustSubtitleOffset(-2000L) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                        Text("-2s", color = GlobeColors.OnSurface, fontSize = 11.sp)
                                    }
                                    OutlinedButton(onClick = { viewModel.adjustSubtitleOffset(-500L) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                        Text("-0.5s", color = GlobeColors.OnSurface, fontSize = 11.sp)
                                    }
                                    OutlinedButton(onClick = { viewModel.resetSubtitleOffset() }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                        Text("0s", color = GlobeColors.ElectricCyan, fontSize = 11.sp)
                                    }
                                    OutlinedButton(onClick = { viewModel.adjustSubtitleOffset(+500L) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                        Text("+0.5s", color = GlobeColors.OnSurface, fontSize = 11.sp)
                                    }
                                    OutlinedButton(onClick = { viewModel.adjustSubtitleOffset(+2000L) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                        Text("+2s", color = GlobeColors.OnSurface, fontSize = 11.sp)
                                    }
                                }
                                if (state.onlineSubtitles.size > 1) {
                                    TextButton(onClick = { viewModel.tryNextOnlineSubtitle() }) {
                                        Text(tr("↻ Try Next Synced Subtitle", "↻ تجربة الترجمة المتزامنة التالية"), color = GlobeColors.ElectricCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                    item {
                        TextButton(onClick = { viewModel.disableSubtitles(); showTracksDialog = false }) {
                            Text(tr("Off (Disable Subtitles)", "إيقاف (تعطيل الترجمة)"), color = GlobeColors.OnSurfaceVariant)
                        }
                    }
                    if (state.onlineSubtitles.isNotEmpty()) {
                        item {
                            Text(tr("Online Subtitles (${appSettings.subtitleLanguage} • Best Sync first)", "ترجمات أونلاين (${translateSubtitleLanguage(appSettings.subtitleLanguage, true)} • الأفضل تزامناً أولاً)"), color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        items(state.onlineSubtitles) { sub ->
                            val isActive = state.externalSubtitleLabel == sub.label
                            val badge = sub.syncBadge?.let { " [$it]" }.orEmpty()
                            TextButton(onClick = { viewModel.selectOnlineSubtitle(sub); showTracksDialog = false }) {
                                Text(
                                    text = if (isActive) "✓ ${sub.label}$badge" else "${sub.label}$badge",
                                    color = if (isActive) GlobeColors.ElectricCyan else GlobeColors.OnSurface,
                                )
                            }
                        }
                    }
                    if (state.subtitleTracks.isEmpty() && state.onlineSubtitles.isEmpty() && state.externalSubtitleLabel == null) {
                        item {
                            Text(
                                tr("No embedded or online subtitles found. Tap 'Load .SRT / .VTT Subtitle File' above to attach one.", "لم يتم العثور على ترجمات مدمجة أو أونلاين. اضغط على «تحميل ملف ترجمة .SRT / .VTT» بالأعلى لإرفاق ملف."),
                                color = GlobeColors.OnSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    val embeddedTracks = state.subtitleTracks.filterNot { tr ->
                        val ext = state.externalSubtitleLabel
                        ext != null && tr.label.equals(ext, ignoreCase = true)
                    }
                    items(embeddedTracks) { track ->
                        TextButton(onClick = { viewModel.selectTrack(track); showTracksDialog = false }) {
                            Text(
                                text = if (track.isSelected) "✓ ${track.label}" else track.label,
                                color = if (track.isSelected) GlobeColors.ElectricCyan else GlobeColors.OnSurface,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTracksDialog = false }) {
                    Text(tr("Close", "إغلاق"), color = GlobeColors.ElectricCyan)
                }
            },
        )
    }

    if (showCastDialog) {
        if (!appSettings.canUseCast && !dlnaState.isConnected) {
            AlertDialog(
                onDismissRequest = { showCastDialog = false },
                containerColor = GlobeColors.SurfaceContainer,
                title = {
                    Text(tr("Pro / Ultra Feature", "ميزة باقة Pro / Ultra"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Black)
                },
                text = {
                    Text(
                        tr("Cast to TV (Chromecast, Globe TV & DLNA) is available on Pro (15 Providers) and Ultra plans. Current plan: ${appSettings.effectivePlan.label}.", "البث إلى التلفزيون (Chromecast و Globe TV و DLNA) متاح في باقتي Pro و Ultra. باقتك الحالية: ${appSettings.effectivePlan.localizedLabel(true)}."),
                        color = GlobeColors.OnSurfaceVariant,
                    )
                },
                confirmButton = {
                    TextButton(onClick = { showCastDialog = false }) {
                        Text(tr("OK", "حسناً"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold)
                    }
                },
            )
        } else {
        val activeSubLabel = state.externalSubtitleLabel
        val hasActiveSub = !state.externalSubtitleUrl.isNullOrBlank()
        val hasAnyDevice = chromecastDevices.isNotEmpty() || castDevices.isNotEmpty() || dlnaDevices.isNotEmpty()

        AlertDialog(
            onDismissRequest = { showCastDialog = false },
            containerColor = GlobeColors.SurfaceContainer,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (dlnaState.isConnected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                            contentDescription = null,
                            tint = GlobeColors.ElectricCyan,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            if (dlnaState.isConnected) tr("Connected to TV", "متصل بالتلفزيون") else tr("Cast to TV", "البث إلى التلفزيون"),
                            color = GlobeColors.OnSurface,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    TextButton(onClick = { viewModel.startCastDiscovery() }) {
                        if (isDlnaDiscovering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = GlobeColors.ElectricCyan,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            if (isDlnaDiscovering) tr("Scanning", "جارٍ البحث") else tr("Rescan", "إعادة البحث"),
                            color = GlobeColors.ElectricCyan,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    // Active Connection Card with Disconnect & Stop TV button
                    if (dlnaState.isConnected) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(GlobeColors.PrimaryContainer.copy(alpha = 0.55f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.CastConnected,
                                    contentDescription = null,
                                    tint = GlobeColors.ElectricCyan,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        dlnaState.deviceName,
                                        color = Color.White,
                                        fontWeight = FontWeight.Black,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        tr("Active TV Session • ${dlnaState.targetType.name.replace('_', ' ')}", "جلسة تلفزيون نشطة • ${dlnaState.targetType.name.replace('_', ' ')}"), 
                                        color = GlobeColors.ElectricCyan,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    viewModel.dlnaStopCasting()
                                    showCastDialog = false
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GlobeColors.Error,
                                    contentColor = Color.White,
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr("Disconnect & Stop TV", "قطع الاتصال وإيقاف التلفزيون"), fontWeight = FontWeight.Bold)
                            }
                        }
                        HorizontalDivider(color = GlobeColors.SurfaceContainerHigh)
                    }

                    if (!hasAnyDevice) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GlobeColors.SurfaceContainerHigh)
                                .padding(12.dp),
                        ) {
                            if (isDlnaDiscovering) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = GlobeColors.ElectricCyan,
                                )
                            }
                            Text(
                                if (isDlnaDiscovering) {
                                    tr("Looking for Chromecast, Globe TV & DLNA on Wi-Fi...", "جارٍ البحث عن أجهزة Chromecast و Globe TV و DLNA على الواي فاي...")
                                } else {
                                    tr("No TV found yet — make sure your TV is ON and on the same Wi-Fi.", "لم يتم العثور على تلفزيون بعد — تأكد من تشغيل التلفزيون واتصاله بنفس شبكة الواي فاي.")
                                },
                                color = GlobeColors.OnSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    } else {
                        // 1. Chromecast (Google Cast)
                        if (chromecastDevices.isNotEmpty()) {
                            Text(
                                tr("Chromecast (Google Cast • Auto-Switch TV)", "Chromecast (Google Cast • تشغيل تلقائي على التلفزيون)"),
                                color = Color(0xFF81C784),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            chromecastDevices.forEach { dev ->
                                Button(
                                    onClick = {
                                        viewModel.castCurrentStreamToChromecast(dev)
                                        showCastDialog = false
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF1D3B2B),
                                        contentColor = Color.White,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(horizontalAlignment = Alignment.Start, modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Cast,
                                                contentDescription = null,
                                                tint = Color(0xFF81C784),
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                dev.name,
                                                fontWeight = FontWeight.Black,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text(
                                            "Chromecast • ${dev.description}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF81C784),
                                        )
                                    }
                                }
                            }
                        }

                        // 2. Globe TV App
                        if (castDevices.isNotEmpty()) {
                            Text(
                                tr("Globe TV App (Full Control & Subtitles)", "تطبيق Globe TV (تحكم كامل مع الترجمة)"),
                                color = GlobeColors.ElectricCyan,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            castDevices.forEach { dev ->
                                Button(
                                    onClick = {
                                        viewModel.castCurrentStreamTo(dev.host, dev.port)
                                        showCastDialog = false
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GlobeColors.ElectricCyan,
                                        contentColor = GlobeColors.OnPrimary,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(horizontalAlignment = Alignment.Start, modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Tv,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                dev.name,
                                                fontWeight = FontWeight.Black,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text(
                                            tr("Globe TV App • 2-Way Remote & Subtitles • ${dev.host}", "تطبيق Globe TV • ريموت وترجمة • ${dev.host}"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = GlobeColors.OnPrimary.copy(alpha = 0.85f),
                                        )
                                    }
                                }
                            }
                        }

                        // 3. Direct Cast (DLNA)
                        if (dlnaDevices.isNotEmpty()) {
                            Text(
                                tr("Direct Cast (DLNA • Built-in TV Player)", "بث مباشر (DLNA • مشغل التلفزيون المدمج)"),
                                color = GlobeColors.OnSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            dlnaDevices.forEach { dev ->
                                OutlinedButton(
                                    onClick = {
                                        viewModel.castCurrentStreamToDlna(dev)
                                        showCastDialog = false
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, GlobeColors.ElectricCyan.copy(alpha = 0.55f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(horizontalAlignment = Alignment.Start, modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            dev.name,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            tr("Direct Cast (DLNA) • No TV App • ${dev.manufacturer.ifBlank { "Smart TV" }} (${dev.host})", "بث مباشر (DLNA) • بدون تطبيق • ${dev.manufacturer.ifBlank { "تلفزيون ذكي" }} (${dev.host})"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = GlobeColors.ElectricCyan,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Subtitle status line
                    Text(
                        text = if (hasActiveSub) {
                            tr("CC: ${activeSubLabel ?: "Subtitles"} active", "الترجمة: ${activeSubLabel ?: "مفعّلة"} نشطة")
                        } else {
                            tr("CC: Subtitles will sync automatically when enabled", "الترجمة: ستتم مزامنتها تلقائياً عند التفعيل")
                        },
                        color = if (hasActiveSub) Color(0xFF81C784) else GlobeColors.OnSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )

                    HorizontalDivider(color = GlobeColors.SurfaceContainerHigh)

                    OutlinedTextField(
                        value = manualTvIp,
                        onValueChange = { manualTvIp = it },
                        label = { Text(tr("Or enter Globe TV IP", "أو أدخل عنوان IP لتلفزيون Globe TV")) },
                        placeholder = { Text("192.168.1.50") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = {
                            viewModel.castCurrentStreamTo(manualTvIp)
                            showCastDialog = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(tr("Cast to IP", "البث إلى IP"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold)
                    }
                    castStatus?.let { st ->
                        Text(
                            st,
                            color = if (st.startsWith("✓")) GlobeColors.ElectricCyan else GlobeColors.Error,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCastDialog = false }) {
                    Text(tr("Close", "إغلاق"), color = GlobeColors.ElectricCyan)
                }
            },
        )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { showControls = !showControls },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = viewModel.controller.getOrCreatePlayer()
                    useController = false // Custom Flix Vision-style cinema overlay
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
                    playerViewRef = this
                }
            },
            update = { pv ->
                val curPlayer = viewModel.controller.getOrCreatePlayer()
                if (pv.player !== curPlayer) {
                    pv.player = curPlayer
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Instant zero-rebuffer subtitle overlay (renders online/external SRT & VTT cues reliably across HLS/MP4/MKV)
        val activeCue = state.activeCueText
        if (!activeCue.isNullOrBlank() && !dlnaState.isConnected) {
            val mobileSubSp = when (appSettings.subtitleSize) {
                SubtitleSizeOption.SMALL -> 16.sp
                SubtitleSizeOption.MEDIUM -> 20.sp
                SubtitleSizeOption.LARGE -> 24.sp
                SubtitleSizeOption.EXTRA_LARGE -> 28.sp
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        bottom = if (showControls) 104.dp else 26.dp,
                    )
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xBA000000))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = activeCue,
                    color = Color(subColorArgb),
                    fontSize = mobileSubSp,
                    lineHeight = mobileSubSp * 1.28f,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = androidx.compose.ui.text.TextStyle(
                        shadow = androidx.compose.ui.graphics.Shadow(
                            color = Color.Black,
                            offset = androidx.compose.ui.geometry.Offset(2f, 2f),
                            blurRadius = 4f,
                        ),
                    ),
                )
            }
        }

        if (state.isBuffering || state.failoverStatus != null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(color = GlobeColors.ElectricCyan)
                state.failoverStatus?.let { msg ->
                    Text(
                        text = msg,
                        color = GlobeColors.OnSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(GlobeColors.NearBlack.copy(alpha = 0.78f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Floating "Next Episode" CTA during the last 90 seconds (credits window) of a series episode
        val remainingMs = (state.durationMs - state.positionMs).coerceAtLeast(0L)
        val showNextEpisodeCta = nextEpisodeContext != null &&
            !state.isLive &&
            state.durationMs > 120_000L &&
            remainingMs <= 90_000L
        if (showNextEpisodeCta || isLoadingNextEpisode || nextEpisodeError != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 92.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                nextEpisodeError?.let { err ->
                    Text(
                        text = err,
                        color = GlobeColors.Error,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.8f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                nextEpisodeContext?.let { nextCtx ->
                    Button(
                        onClick = viewModel::playNextEpisode,
                        enabled = !isLoadingNextEpisode,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlobeColors.ElectricCyan,
                            contentColor = GlobeColors.OnPrimary,
                        ),
                    ) {
                        if (isLoadingNextEpisode) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = GlobeColors.OnPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Loading ${nextCtx.formattedNextCode()}...", "جارٍ تحميل ${nextCtx.formattedNextCode()}..."), fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Next Episode • ${nextCtx.formattedNextCode()}", "الحلقة التالية • ${nextCtx.formattedNextCode()}"), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (showControls) {
            if (isLocked) {
                IconButton(
                    onClick = { isLocked = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .clip(CircleShape)
                        .background(GlobeColors.NearBlack.copy(alpha = 0.75f)),
                ) {
                    Icon(Icons.Default.Lock, contentDescription = "Unlock", tint = GlobeColors.ElectricCyan)
                }
            } else {
                // Top Bar: Back, Title, Aspect Ratio, Speed, Subtitles/Audio, External Player, Lock
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)))
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(state.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (state.isLive) {
                                Text(tr("● LIVE", "● مباشر"), color = GlobeColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.availableSources.size > 1) {
                            IconButton(
                                onClick = {
                                    controlsTouchSeq++
                                    showSourcesDialog = true
                                },
                            ) {
                                Icon(Icons.Rounded.Layers, contentDescription = "Sources", tint = GlobeColors.ElectricCyan)
                            }
                        }
                        if (state.videoQualities.size > 1) {
                            IconButton(
                                onClick = {
                                    controlsTouchSeq++
                                    showQualityDialog = true
                                },
                            ) {
                                Icon(Icons.Rounded.HighQuality, contentDescription = "Quality", tint = Color.White)
                            }
                        }
                        IconButton(onClick = {
                            aspectMode = when (aspectMode) {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                        }) {
                            Icon(Icons.Default.AspectRatio, contentDescription = "Aspect", tint = Color.White)
                        }
                        IconButton(onClick = {
                            val speeds = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
                            val next = speeds[(speeds.indexOf(state.playbackSpeed).let { if (it < 0) 1 else it } + 1) % speeds.size]
                            viewModel.setPlaybackSpeed(next)
                        }) {
                            Icon(
                                Icons.Rounded.Speed,
                                contentDescription = "Speed ${state.playbackSpeed}x",
                                tint = if (state.playbackSpeed != 1.0f) GlobeColors.ElectricCyan else Color.White,
                            )
                        }
                        IconButton(onClick = { showTracksDialog = true }) {
                            Icon(
                                Icons.Rounded.ClosedCaption,
                                contentDescription = "Tracks",
                                tint = if (!state.externalSubtitleUrl.isNullOrBlank()) Color(0xFF81C784) else Color.White,
                            )
                        }
                        IconButton(onClick = { showCastDialog = true }) {
                            Icon(
                                imageVector = if (dlnaState.isConnected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                contentDescription = if (dlnaState.isConnected) tr("Connected to TV", "متصل بالتلفزيون") else tr("Cast to TV", "البث إلى التلفزيون"),
                                tint = if (dlnaState.isConnected) GlobeColors.ElectricCyan else Color.White,
                            )
                        }
                        IconButton(onClick = {
                            if (state.streamUrl.isNotBlank()) {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(state.streamUrl), "video/*")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(Intent.createChooser(intent, "Open in External Player")) }
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "External Player", tint = Color.White)
                        }
                        IconButton(onClick = { isLocked = true }) {
                            Icon(Icons.Default.LockOpen, contentDescription = "Lock", tint = Color.White)
                        }
                    }
                }

                // Center Playback Controls (-10s / Play-Pause / +10s)
                if (!state.isBuffering && state.failoverStatus == null) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                controlsTouchSeq++
                                viewModel.seekBy(-seekStepMs)
                            },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f)),
                        ) {
                            Icon(Icons.Default.Replay10, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        IconButton(
                            onClick = {
                                controlsTouchSeq++
                                viewModel.togglePlayPause()
                            },
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(GlobeColors.ElectricCyan),
                        ) {
                            Icon(
                                imageVector = if (isEffectivelyPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = GlobeColors.OnPrimary,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                controlsTouchSeq++
                                viewModel.seekBy(seekStepMs)
                            },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f)),
                        ) {
                            Icon(Icons.Default.Forward10, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                    }
                }

                // Bottom Seekbar & Time (LTR protected)
                LtrTemporalBox(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Column {
                        state.errorMessage?.let { err ->
                            Text(err, color = GlobeColors.Error, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!state.isLive && state.durationMs > 0L) {
                            val displayPos = if (isScrubbing) scrubPositionMs else state.positionMs
                            Slider(
                                value = displayPos.toFloat().coerceIn(0f, state.durationMs.toFloat()),
                                onValueChange = {
                                    isScrubbing = true
                                    scrubPositionMs = it.toLong()
                                },
                                onValueChangeFinished = {
                                    controlsTouchSeq++
                                    viewModel.seekTo(scrubPositionMs)
                                    isScrubbing = false
                                },
                                valueRange = 0f..state.durationMs.toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = GlobeColors.ElectricCyan,
                                    activeTrackColor = GlobeColors.ElectricCyan,
                                    inactiveTrackColor = GlobeColors.SurfaceContainerHigh,
                                ),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(formatMs(displayPos), color = Color.White, fontSize = 12.sp)
                                Text(formatMs(state.durationMs), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // Full-Screen Dedicated TV Remote Control UI (Unified for Chromecast, Globe TV App, and DLNA)
        if (dlnaState.isConnected) {
            var dlnaScrubbing by remember { mutableStateOf(false) }
            var dlnaScrubPosMs by remember { mutableStateOf(0L) }
            val displayedPos = if (dlnaScrubbing) dlnaScrubPosMs else dlnaState.positionMs
            val totalDur = dlnaState.durationMs.coerceAtLeast(1L)
            val remoteArtwork = dlnaState.artworkUrl ?: artworkUrl
            val activeSubLabel = dlnaState.subtitleLabel ?: state.externalSubtitleLabel
            val hasSub = !dlnaState.subtitleUrl.isNullOrBlank() || !state.externalSubtitleUrl.isNullOrBlank()

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A0D14))
                    .pointerInput(Unit) {},
            ) {
                if (!remoteArtwork.isNullOrBlank()) {
                    AsyncImage(
                        model = remoteArtwork,
                        contentDescription = dlnaState.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xD907090F),
                                    Color(0xA607090F),
                                    Color(0xEB07090F),
                                    Color(0xFA07090F),
                                ),
                            ),
                        ),
                )

                // Top Remote Bar (Back to Mini Bar + Title/Device + Icon-First Sources/CC/CastConnected)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f)),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Minimize to Mini Bar", tint = Color.White)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dlnaState.title.ifBlank { state.title },
                                color = Color.White,
                                fontWeight = FontWeight.Black,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.CastConnected,
                                    contentDescription = null,
                                    tint = GlobeColors.ElectricCyan,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = dlnaState.deviceName.ifBlank { tr("Smart TV", "تلفزيون ذكي") },
                                    color = GlobeColors.ElectricCyan,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.availableSources.size > 1) {
                            IconButton(
                                onClick = { showSourcesDialog = true },
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.10f)),
                            ) {
                                Icon(Icons.Rounded.Layers, contentDescription = "Sources", tint = GlobeColors.ElectricCyan)
                            }
                        }
                        IconButton(
                            onClick = { showTracksDialog = true },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (hasSub) Color(0x3381C784) else Color.White.copy(alpha = 0.10f)),
                        ) {
                            Icon(
                                Icons.Rounded.ClosedCaption,
                                contentDescription = "Subtitles",
                                tint = if (hasSub) Color(0xFF81C784) else Color.White,
                            )
                        }
                        IconButton(
                            onClick = { showCastDialog = true },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(GlobeColors.ElectricCyan.copy(alpha = 0.22f)),
                        ) {
                            Icon(Icons.Rounded.CastConnected, contentDescription = "Cast Options / Disconnect", tint = GlobeColors.ElectricCyan)
                        }
                    }
                }

                // Center Sleek Circular Media Transport Controls
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { viewModel.dlnaSeekBy(-30_000L) },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f)),
                        ) {
                            Icon(Icons.Rounded.Replay30, contentDescription = "Rewind 30s", tint = Color.White, modifier = Modifier.size(26.dp))
                        }

                        IconButton(
                            onClick = { viewModel.dlnaSeekBy(-seekStepMs) },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f)),
                        ) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "Rewind ${appSettings.seekStepSeconds}s", tint = Color.White, modifier = Modifier.size(30.dp))
                        }

                        IconButton(
                            onClick = { viewModel.dlnaTogglePlayPause() },
                            modifier = Modifier
                                .size(74.dp)
                                .clip(CircleShape)
                                .background(GlobeColors.ElectricCyan),
                        ) {
                            Icon(
                                imageVector = if (dlnaState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (dlnaState.isPlaying) "Pause TV" else "Play TV",
                                tint = GlobeColors.OnPrimary,
                                modifier = Modifier.size(42.dp),
                            )
                        }

                        IconButton(
                            onClick = { viewModel.dlnaSeekBy(seekStepMs) },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f)),
                        ) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "Forward ${appSettings.seekStepSeconds}s", tint = Color.White, modifier = Modifier.size(30.dp))
                        }

                        IconButton(
                            onClick = { viewModel.dlnaSeekBy(30_000L) },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f)),
                        ) {
                            Icon(Icons.Rounded.Forward30, contentDescription = "Forward 30s", tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }

                    // Next Episode pill if watching a series
                    nextEpisodeContext?.let { nextCtx ->
                        Button(
                            onClick = { viewModel.playNextEpisode() },
                            enabled = !isLoadingNextEpisode,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.14f),
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(24.dp),
                        ) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = GlobeColors.ElectricCyan, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (isLoadingNextEpisode) tr("Loading ${nextCtx.formattedNextCode()}...", "جارٍ تحميل ${nextCtx.formattedNextCode()}...") else tr("Next Episode • ${nextCtx.formattedNextCode()}", "الحلقة التالية • ${nextCtx.formattedNextCode()}"),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                // Bottom Bar: Synced Seek Slider + Sleek TV Volume + Speed + Stop TV
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!dlnaState.isLive && dlnaState.durationMs > 0L) {
                        LtrTemporalBox(modifier = Modifier.fillMaxWidth()) {
                            Column {
                                Slider(
                                    value = (displayedPos.toFloat() / totalDur.toFloat()).coerceIn(0f, 1f),
                                    onValueChange = { frac ->
                                        dlnaScrubbing = true
                                        dlnaScrubPosMs = (frac * totalDur).toLong()
                                    },
                                    onValueChangeFinished = {
                                        viewModel.dlnaSeekTo(dlnaScrubPosMs)
                                        dlnaScrubbing = false
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = GlobeColors.ElectricCyan,
                                        activeTrackColor = GlobeColors.ElectricCyan,
                                        inactiveTrackColor = GlobeColors.SurfaceContainerHigh,
                                    ),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(formatMs(displayedPos), color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                    Text(formatMs(dlnaState.durationMs), color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(GlobeColors.ElectricCyan),
                            )
                            Text(
                                if (dlnaState.isLive) tr("LIVE on ${dlnaState.deviceName}", "بث مباشر على ${dlnaState.deviceName}") else tr("Playing on ${dlnaState.deviceName}", "قيد التشغيل على ${dlnaState.deviceName}"),
                                color = GlobeColors.ElectricCyan,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }

                    // Bottom Action Strip: TV Volume + Speed + Stop TV
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // TV Volume Control Pill
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.White.copy(alpha = 0.10f))
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(
                                onClick = { viewModel.dlnaAdjustVolume(-5) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(Icons.Rounded.VolumeDown, contentDescription = "Volume Down", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            IconButton(
                                onClick = { viewModel.dlnaToggleMute() },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = if (dlnaState.isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                    contentDescription = "Mute",
                                    tint = if (dlnaState.isMuted) GlobeColors.Error else GlobeColors.ElectricCyan,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Text(
                                text = if (dlnaState.isMuted) "0%" else "${dlnaState.volume}%",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            IconButton(
                                onClick = { viewModel.dlnaAdjustVolume(+5) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(Icons.Rounded.VolumeUp, contentDescription = "Volume Up", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Playback Speed Toggle (Globe TV & Chromecast)
                            if (dlnaState.targetType != com.globeiptv.core.pairing.CastTargetType.DLNA) {
                                IconButton(
                                    onClick = {
                                        val speeds = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
                                        val next = speeds[(speeds.indexOf(dlnaState.playbackSpeed).let { if (it < 0) 1 else it } + 1) % speeds.size]
                                        viewModel.remoteSetPlaybackSpeed(next)
                                    },
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.10f)),
                                ) {
                                    Icon(
                                        Icons.Rounded.Speed,
                                        contentDescription = "Speed ${dlnaState.playbackSpeed}x",
                                        tint = if (dlnaState.playbackSpeed != 1.0f) GlobeColors.ElectricCyan else Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            // Stop TV / Disconnect Button
                            Button(
                                onClick = { viewModel.dlnaStopCasting() },
                                colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.Error, contentColor = Color.White),
                                shape = RoundedCornerShape(24.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr("Stop TV", "إيقاف التلفزيون"), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileDownloadsScreen(
    onPlayLocal: (String, String) -> Unit,
    viewModel: com.globeiptv.feature.player.DownloadsViewModel = hiltViewModel(),
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack)
            .padding(GlobeMetrics.MobilePagePadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = tr("Offline Downloads (${downloads.size})", "التحميلات بدون إنترنت (${downloads.size})"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = GlobeColors.OnSurface,
            )
            Text(
                text = tr("Downloaded movies & episodes play without Internet.", "الأفلام والحلقات المحمّلة تعمل بدون إنترنت."),
                style = MaterialTheme.typography.bodySmall,
                color = GlobeColors.OnSurfaceVariant,
            )
        }
        if (downloads.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("No offline downloads yet", "لا توجد تحميلات بدون إنترنت بعد"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                        Text(
                            tr("Tap the ⬇ download icon next to any source when watching a movie or episode to save it offline.", "اضغط على أيقونة التحميل ⬇ بجانب أي مصدر عند مشاهدة فيلم أو حلقة لحفظه للمشاهدة بدون إنترنت."),
                            color = GlobeColors.OnSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        items(downloads, key = { it.id }) { item ->
            val sizeMb = item.sizeBytes / (1024.0 * 1024.0)
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!item.posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = item.posterUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(56.dp)
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(item.title, color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val statusText = when (item.status) {
                                com.globeiptv.core.player.OfflineDownloadStatus.DOWNLOADING ->
                                    tr("Downloading ${item.progressPercent}% • ${String.format(java.util.Locale.US, "%.1f MB", sizeMb)}", "جارٍ التحميل ${item.progressPercent}% • ${String.format(java.util.Locale.US, "%.1f MB", sizeMb)}")
                                com.globeiptv.core.player.OfflineDownloadStatus.COMPLETED ->
                                    tr("✓ Ready Offline • ${String.format(java.util.Locale.US, "%.1f MB", sizeMb)}", "✓ جاهز بدون إنترنت • ${String.format(java.util.Locale.US, "%.1f MB", sizeMb)}")
                                com.globeiptv.core.player.OfflineDownloadStatus.FAILED ->
                                    tr("✕ Failed: ${item.errorMessage ?: "Unknown error"}", "✕ فشل: ${item.errorMessage ?: "خطأ غير معروف"}")
                            }
                            Text(
                                text = statusText,
                                color = when (item.status) {
                                    com.globeiptv.core.player.OfflineDownloadStatus.COMPLETED -> Color(0xFF66BB6A)
                                    com.globeiptv.core.player.OfflineDownloadStatus.FAILED -> GlobeColors.Error
                                    else -> GlobeColors.ElectricCyan
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (item.status == com.globeiptv.core.player.OfflineDownloadStatus.COMPLETED) {
                            IconButton(onClick = { onPlayLocal(item.title, item.localFileUriString()) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play Offline", tint = GlobeColors.ElectricCyan)
                            }
                        }
                        IconButton(onClick = { viewModel.deleteDownload(item.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = GlobeColors.Error)
                        }
                    }
                    if (item.status == com.globeiptv.core.player.OfflineDownloadStatus.DOWNLOADING) {
                        LinearProgressIndicator(
                            progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
                            color = GlobeColors.ElectricCyan,
                            trackColor = GlobeColors.SurfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MobilePlaylistsScreen(
    viewModel: PlaylistsViewModel = hiltViewModel(),
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val progress by viewModel.importProgress.collectAsStateWithLifecycle()
    val status by viewModel.statusMessage.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack)
            .padding(GlobeMetrics.MobilePagePadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr("Load Free Public Channels (iptv-org)", "تحميل قنوات مجانية عامة (iptv-org)"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = GlobeColors.ElectricCyan,
                    )
                    Text(
                        text = tr("One-tap open-source free-to-air live TV playlists.", "قوائم قنوات بث مباشر مجانية مفتوحة المصدر بضغطة واحدة."),
                        style = MaterialTheme.typography.bodySmall,
                        color = GlobeColors.OnSurfaceVariant,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            Button(
                                onClick = { viewModel.loadFreePublicChannels(com.globeiptv.feature.playlists.PublicIptvPreset.ARABIC) },
                                colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                            ) {
                                Text(tr("Arabic TV", "قنوات عربية"), fontWeight = FontWeight.Bold)
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = { viewModel.loadFreePublicChannels(com.globeiptv.feature.playlists.PublicIptvPreset.EGYPT) },
                            ) {
                                Text(tr("Egypt TV", "قنوات مصرية"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold)
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = { viewModel.loadFreePublicChannels(com.globeiptv.feature.playlists.PublicIptvPreset.GLOBAL) },
                            ) {
                                Text(tr("Global TV", "قنوات عالمية"), color = GlobeColors.OnSurface)
                            }
                        }
                    }
                }
            }
        }
        item {
            Text(tr("M3U / M3U8 Subscriptions", "اشتراكات M3U / M3U8"), style = MaterialTheme.typography.titleLarge, color = GlobeColors.OnSurface)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(tr("Playlist Name", "اسم القائمة")) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text(tr("M3U / M3U8 URL", "رابط M3U / M3U8")) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    if (url.isNotBlank()) {
                        viewModel.addAndImportPlaylist(name, url)
                        name = ""
                        url = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
            ) {
                Text(tr("Add & Import Playlist", "إضافة واستيراد القائمة"))
            }
            progress?.let { p ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (p.errorMessage != null) tr("Error: ${p.errorMessage}", "خطأ: ${p.errorMessage}") else tr("Imported ${p.insertedCount} entries", "تم استيراد ${p.insertedCount} قناة/عنصر"),
                    color = if (p.errorMessage != null) GlobeColors.Error else GlobeColors.ElectricCyan,
                )
            }
            status?.let { Text(it, color = GlobeColors.OnSurfaceVariant) }
        }
        items(playlists, key = { it.id }) { pl ->
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(pl.name, color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                        Text(tr("${pl.entryCount} entries", "${pl.entryCount} عنصر"), color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = { viewModel.refreshPlaylist(pl) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlobeColors.SurfaceContainerHigh,
                            contentColor = GlobeColors.OnSurface,
                        ),
                    ) {
                        Text(tr("Refresh", "تحديث"))
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileTrailerScreen(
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(GlobeColors.SurfaceContainerLow)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = if (title.isNotBlank()) tr("$title — Trailer", "$title — الإعلان") else tr("Trailer", "الإعلان"),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (youtubeId.isNotBlank()) {
                TextButton(onClick = openExternalYoutube) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = GlobeColors.ElectricCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("YouTube", color = GlobeColors.ElectricCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = GlobeColors.ElectricCyan)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            if (youtubeId.isBlank()) {
                Text(tr("No trailer available for this title yet.", "لا يتوفر إعلان لهذا العمل حالياً."), color = GlobeColors.OnSurfaceVariant)
            } else if (embedError != null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    Text(
                        text = tr("YouTube blocked in-app playback ($embedError)", "حظر يوتيوب التشغيل داخل التطبيق ($embedError)"),
                        color = GlobeColors.OnSurface,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = tr("Tap below to watch the trailer directly in the YouTube app or browser.", "اضغط بالأسفل لمشاهدة الإعلان مباشرة في تطبيق يوتيوب أو المتصفح."),
                        color = GlobeColors.OnSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = openExternalYoutube,
                        colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                )
            }
        }
    }
}

@Composable
private fun MobileFavoritesScreen(
    onOpenMenu: () -> Unit,
    onOpenEntry: (Long) -> Unit,
    onOpenDiscovery: (String) -> Unit,
    viewModel: FavoritesViewModel = hiltViewModel(),
) {
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack),
        contentPadding = PaddingValues(GlobeMetrics.MobilePagePadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(onClick = onOpenMenu) {
                    Icon(Icons.Default.Menu, contentDescription = "Menu", tint = GlobeColors.ElectricCyan)
                }
                Column {
                    Text(
                        text = tr("Favorites", "المفضلة"),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = GlobeColors.ElectricCyan,
                    )
                    Text(
                        text = tr("${favorites.size} saved title(s)", "${favorites.size} عمل محفوظ"),
                        style = MaterialTheme.typography.bodySmall,
                        color = GlobeColors.OnSurfaceVariant,
                    )
                }
            }
        }
        if (favorites.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                    Column(Modifier.padding(20.dp)) {
                        Text(tr("No favorites yet", "لا توجد مفضلات بعد"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr("Tap the Favorite button on any Movie, TV Series, K-Drama, Kids title, or Channel to save it here.", "اضغط على زر المفضلة في أي فيلم أو مسلسل أو دراما كورية أو عمل أطفال أو قناة لحفظه هنا."),
                            color = GlobeColors.OnSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(favorites.chunked(3)) { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowItems.forEach { fav ->
                        MobileFavoriteCard(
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
                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun MobileFavoriteCard(
    fav: FavoriteItemEntity,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(modifier = modifier.clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(GlobeMetrics.CardCornerRadius))
                .background(GlobeColors.SurfaceContainerHigh),
        ) {
            AsyncImage(
                model = fav.posterUrl,
                contentDescription = fav.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            fav.rating?.let { r ->
                Text(
                    text = "★ $r",
                    color = Color(0xFF0A0A0F),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFF5C518))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(fav.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = GlobeColors.OnSurface, style = MaterialTheme.typography.bodySmall)
        fav.year?.let { Text(it.toString(), color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp) }
    }
}

@Composable
private fun MobileSettingsScreen(
    updateViewModel: UpdateViewModel,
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
    var tmdbKey by remember(settings.optionalTmdbApiKey) { mutableStateOf(settings.optionalTmdbApiKey) }
    var omdbKey by remember(settings.optionalOmdbApiKey) { mutableStateOf(settings.optionalOmdbApiKey) }
    val context = LocalContext.current
    val jsonFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                viewModel.importProvidersJson(raw)
            }
        }
    }
    var providersUrl by remember { mutableStateOf("") }
    var providersJson by remember { mutableStateOf("") }
    LaunchedEffect(scraperImportState.successSeq) {
        if (scraperImportState.successSeq > 0) {
            providersUrl = ""
            providersJson = ""
        }
    }

    val isArabic = LocalIsArabic.current
    val aspectLabel = translateAspectMode(settings.preferredAspectMode, isArabic)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack),
        contentPadding = PaddingValues(GlobeMetrics.MobilePagePadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                text = tr("Settings", "الإعدادات"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = GlobeColors.OnSurface,
            )
            status?.let {
                Spacer(Modifier.height(4.dp))
                Text(translateUiStatus(it, isArabic), color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
            }
        }

        // ── GENERAL ──
        item { SettingsSectionHeader(tr("GENERAL", "عام")) }
        item {
            SettingsCardTile(
                title = "App Language / اللغة",
                subtitle = settings.language.localizedLabel(isArabic),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        AppLanguage.SYSTEM to tr("System", "تلقائي"),
                        AppLanguage.ARABIC to "العربية",
                        AppLanguage.ENGLISH to "EN",
                    ).forEach { (lang, label) ->
                        FilterChip(
                            selected = settings.language == lang,
                            onClick = { viewModel.setLanguage(lang) },
                            label = { Text(label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = GlobeColors.ElectricCyan,
                                selectedLabelColor = GlobeColors.OnPrimary,
                            ),
                        )
                    }
                }
            }
        }
        item {
            SettingsCheckTile(
                title = tr("HD Posters Only", "بوسترات عالية الدقة فقط"),
                subtitle = tr("Load high-resolution movie & series artwork", "تحميل صور الأفلام والمسلسلات بدقة عالية"),
                checked = settings.hdPostersOnly,
                onCheckedChange = viewModel::setHdPostersOnly,
            )
        }
        item {
            SettingsCheckTile(
                title = tr("Hide Watched Movies & Series", "إخفاء الأفلام والمسلسلات المشاهَدة"),
                subtitle = tr("Remove already-watched titles from catalog lists", "إزالة الأعمال التي تمت مشاهدتها من قوائم الكتالوج"),
                checked = settings.hideWatchedItems,
                onCheckedChange = viewModel::setHideWatchedItems,
            )
        }
        item {
            SettingsCheckTile(
                title = tr("Hide Watched Episodes", "إخفاء الحلقات المشاهَدة"),
                subtitle = tr("Hide completed episodes inside series views", "إخفاء الحلقات المكتملة داخل صفحة المسلسل"),
                checked = settings.hideWatchedEpisodes,
                onCheckedChange = viewModel::setHideWatchedEpisodes,
            )
        }

        // ── TRAKT.TV SYNC ──
        item { SettingsSectionHeader(tr("TRAKT.TV SYNC", "مزامنة TRAKT.TV")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(GlobeColors.SurfaceContainer)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (settings.isTraktConnected) {
                        tr("✓ Connected to Trakt as @${settings.traktUsername.ifBlank { "user" }}", "✓ متصل بحساب Trakt: @${settings.traktUsername.ifBlank { "user" }}")
                    } else {
                        tr("Sign in with one tap to sync watched history, Continue Watching, Watchlist, Calendar & Recommendations", "سجّل الدخول بضغطة واحدة لمزامنة سجل المشاهدة ومتابعة المشاهدة وقائمة المشاهدة وجدول الحلقات والتوصيات")
                    },
                    color = if (settings.isTraktConnected) GlobeColors.ElectricCyan else GlobeColors.OnSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (settings.isTraktConnected) FontWeight.Bold else FontWeight.Normal,
                )
                traktState.stats?.let { st ->
                    val hours = st.totalMinutes / 60L
                    val timeLabel = if (hours >= 24L) "${hours / 24L}d ${hours % 24L}h" else "${hours}h"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GlobeColors.SurfaceContainerHigh)
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${st.moviesWatched}", color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Black, fontSize = 15.sp)
                            Text(tr("Movies", "أفلام"), color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${st.episodesWatched}", color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Black, fontSize = 15.sp)
                            Text(tr("Episodes", "حلقات"), color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(timeLabel, color = Color(0xFFF5C518), fontWeight = FontWeight.Black, fontSize = 15.sp)
                            Text(tr("Watched", "مشاهَد"), color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${st.ratingsCount}", color = Color(0xFF66BB6A), fontWeight = FontWeight.Black, fontSize = 15.sp)
                            Text(tr("Ratings", "تقييمات"), color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp)
                        }
                    }
                }
                traktState.deviceCode?.let { dc ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF102030))
                            .border(1.dp, GlobeColors.ElectricCyan, RoundedCornerShape(10.dp))
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(tr("Activation Code", "رمز التفعيل"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                        Text(dc.userCode, color = GlobeColors.ElectricCyan, fontSize = 28.sp, fontWeight = FontWeight.Black)
                        Button(
                            onClick = {
                                runCatching {
                                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Trakt Code", dc.userCode))
                                }
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse(dc.verificationUrl),
                                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(tr("Copy Code & Open Trakt", "نسخ الرمز وفتح Trakt"))
                        }
                        Text(tr("Paste the code on ${dc.verificationUrl} and tap Allow", "الصق الرمز في ${dc.verificationUrl} واضغط سماح (Allow)"), color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp)
                        TextButton(onClick = viewModel::cancelTraktDeviceLogin) {
                            Text(tr("Cancel", "إلغاء"), color = Color(0xFFFF6B6B))
                        }
                    }
                }
                traktState.status?.let {
                    Text(it, color = GlobeColors.ElectricCyan, fontSize = 12.sp)
                }
                traktState.error?.let {
                    Text(it, color = Color(0xFFFF6B6B), fontSize = 12.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!settings.isTraktConnected) {
                        Button(
                            onClick = { viewModel.startTraktDeviceLogin() },
                            enabled = !traktState.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (traktState.isBusy) tr("Waiting for Trakt...", "بانتظار Trakt...") else tr("Sign in with Trakt", "تسجيل الدخول عبر Trakt"))
                        }
                    } else {
                        Button(
                            onClick = { viewModel.syncTraktNow() },
                            enabled = !traktState.isBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (traktState.isBusy) tr("Syncing...", "جارٍ المزامنة...") else tr("Sync Now", "مزامنة الآن"))
                        }
                        OutlinedButton(onClick = viewModel::disconnectTrakt) {
                            Text(tr("Disconnect", "فصل الحساب"))
                        }
                    }
                }
            }
        }
        item {
            SettingsCheckTile(
                title = tr("Android 8 Low-RAM Buffer (12 MB)", "وضع توفير الذاكرة للأجهزة الضعيفة (12 MB)"),
                subtitle = tr("Prevents OOM crashes on 1–2 GB RAM devices", "يمنع توقف التطبيق على أجهزة الذاكرة 1–2 جيجابايت"),
                checked = settings.lowRamBufferMode,
                onCheckedChange = viewModel::setLowRamBuffer,
            )
        }

        // ── CONTENT PLAYBACK ──
        item { SettingsSectionHeader(tr("CONTENT PLAYBACK", "تشغيل المحتوى")) }
        item {
            SettingsClickTile(
                title = tr("Default Player", "المشغل الافتراضي"),
                subtitle = settings.defaultPlayer.localizedLabel(isArabic),
                onClick = viewModel::cycleDefaultPlayer,
            )
        }
        item {
            SettingsClickTile(
                title = tr("Preferred Aspect Ratio", "نسبة العرض المفضلة"),
                subtitle = aspectLabel,
                onClick = viewModel::cycleAspectMode,
            )
        }
        item {
            SettingsClickTile(
                title = tr("Seek Forward / Rewind Step", "مدة التقديم والترجيع"),
                subtitle = tr("${settings.seekStepSeconds} seconds", "${settings.seekStepSeconds} ثانية"),
                onClick = viewModel::cycleSeekStep,
            )
        }
        item {
            SettingsCheckTile(
                title = tr("Auto-Resume Playback", "استئناف التشغيل تلقائياً"),
                subtitle = tr("Resume movies & series where you left off", "استكمال الأفلام والمسلسلات من حيث توقفت"),
                checked = settings.autoResumePlayback,
                onCheckedChange = viewModel::setAutoResume,
            )
        }
        item {
            SettingsCheckTile(
                title = tr("Auto-Play Next Episode", "تشغيل الحلقة التالية تلقائياً"),
                subtitle = tr("Automatically start the next episode in a series", "بدء الحلقة التالية تلقائياً في المسلسلات"),
                checked = settings.autoPlayNextEpisode,
                onCheckedChange = viewModel::setAutoPlayNextEpisode,
            )
        }

        // ── SUBTITLES ──
        item { SettingsSectionHeader(tr("SUBTITLES", "الترجمة")) }
        item {
            SettingsCheckTile(
                title = tr("Auto-Enable Subtitles", "تفعيل الترجمة تلقائياً"),
                subtitle = tr("Automatically select preferred subtitle track when available", "اختيار مسار الترجمة المفضل تلقائياً عند توفره"),
                checked = settings.autoEnableSubtitles,
                onCheckedChange = viewModel::setAutoEnableSubtitles,
            )
        }
        item {
            SettingsClickTile(
                title = tr("Subtitle Language", "لغة الترجمة"),
                subtitle = translateSubtitleLanguage(settings.subtitleLanguage, isArabic),
                onClick = viewModel::cycleSubtitleLanguage,
            )
        }
        item {
            SettingsClickTile(
                title = tr("Subtitle Text Size", "حجم خط الترجمة"),
                subtitle = settings.subtitleSize.localizedLabel(isArabic),
                onClick = viewModel::cycleSubtitleSize,
            )
        }
        item {
            SettingsClickTile(
                title = tr("Subtitle Text Color", "لون خط الترجمة"),
                subtitle = settings.subtitleColor.localizedLabel(isArabic),
                onClick = viewModel::cycleSubtitleColor,
            )
        }
        item {
            SettingsClickTile(
                title = tr("Subtitle Encoding", "ترميز الترجمة"),
                subtitle = settings.subtitleEncoding,
                onClick = viewModel::cycleSubtitleEncoding,
            )
        }

        // ── FREE METADATA & JSON SCRAPER ──
        item {
            SettingsSectionHeader(
                if (settings.isAdminSignedIn) tr("METADATA & JSON SCRAPER", "البيانات الوصفية ومزوّدو JSON") else tr("METADATA", "البيانات الوصفية"),
            )
        }
        item {
            SettingsCheckTile(
                title = tr("Auto IMDb Rating & Cast Info", "تقييمات IMDb ومعلومات طاقم التمثيل تلقائياً"),
                subtitle = tr("Fetch free IMDb ratings, cast, director & trailers", "جلب تقييمات IMDb وطاقم العمل والمخرج والإعلانات مجاناً"),
                checked = settings.imdbEnrichmentEnabled,
                onCheckedChange = viewModel::setImdbEnrichment,
            )
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Optional Free API Keys", "مفاتيح API مجانية (اختياري)"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = tmdbKey, onValueChange = { tmdbKey = it }, label = { Text(tr("TMDB API Key (Optional)", "مفتاح TMDB API (اختياري)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = omdbKey, onValueChange = { omdbKey = it }, label = { Text(tr("OMDb API Key (Optional)", "مفتاح OMDb API (اختياري)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = { viewModel.saveOptionalKeys(tmdbKey, omdbKey) },
                        colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                    ) {
                        Text(tr("Save Keys", "حفظ المفاتيح"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (settings.isAdminSignedIn) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(tr("JSON Scraper Manager (Admin Only)", "إدارة مزوّدي JSON (للمشرف فقط)"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                        Text(tr("${providers.size} provider(s) configured • Auto-syncs every 12h", "${providers.size} مزوّد مُعدّ • مزامنة تلقائية كل 12 ساعة"), color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = providersUrl,
                        onValueChange = { providersUrl = it },
                        label = { Text(tr("providers.json URL (from Internet)", "رابط providers.json (من الإنترنت)")) },
                        placeholder = { Text("https://example.com/providers.json") },
                        singleLine = true,
                        enabled = !scraperImportState.isLoading,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { viewModel.importProvidersFromUrl(providersUrl) },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            Button(
                                onClick = { viewModel.importProvidersFromUrl(providersUrl) },
                                enabled = !scraperImportState.isLoading,
                                colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                            ) {
                                if (scraperImportState.isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = GlobeColors.OnPrimary,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(tr("Importing...", "جارٍ الاستيراد..."), fontWeight = FontWeight.Bold)
                                } else {
                                    Text(tr("Import URL", "استيراد الرابط"), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = { jsonFilePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                                enabled = !scraperImportState.isLoading,
                            ) {
                                Text(tr("Pick .json File", "اختيار ملف .json"), color = GlobeColors.OnSurface)
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = viewModel::syncDefaultProvidersNow,
                                enabled = !scraperImportState.isLoading,
                            ) {
                                Text(tr("Sync GitHub", "مزامنة GitHub"), color = GlobeColors.ElectricCyan)
                            }
                        }
                    }
                    if (scraperImportState.isLoading || scraperImportState.message != null) {
                        val bannerBg = when {
                            scraperImportState.isError -> GlobeColors.Error.copy(alpha = 0.14f)
                            else -> GlobeColors.ElectricCyan.copy(alpha = 0.12f)
                        }
                        val bannerBorder = when {
                            scraperImportState.isError -> GlobeColors.Error.copy(alpha = 0.6f)
                            else -> GlobeColors.ElectricCyan.copy(alpha = 0.5f)
                        }
                        val textColor = if (scraperImportState.isError) GlobeColors.Error else GlobeColors.ElectricCyan
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(bannerBg)
                                .border(1.dp, bannerBorder, RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (scraperImportState.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = GlobeColors.ElectricCyan,
                                )
                            }
                            Text(
                                text = scraperImportState.message.orEmpty(),
                                color = textColor,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = providersJson,
                        onValueChange = { providersJson = it },
                        label = { Text(tr("Or paste providers.json ([...], {...}, or {\"providers\":[...]})", "أو الصق محتوى providers.json")) },
                        maxLines = 3,
                        enabled = !scraperImportState.isLoading,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { viewModel.importProvidersJson(providersJson) },
                        enabled = !scraperImportState.isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.SurfaceContainerHigh, contentColor = GlobeColors.OnSurface),
                    ) {
                        Text(tr("Import Pasted JSON", "استيراد JSON الملصوق"))
                    }
                    if (providers.isNotEmpty()) {
                        val onlineCnt = providerHealth.values.count { it.status == ProviderHealthStatus.ONLINE }
                        val movedCnt = providerHealth.values.count { it.status == ProviderHealthStatus.DOMAIN_CHANGED }
                        val blockedCnt = providerHealth.values.count { it.status == ProviderHealthStatus.BLOCKED }
                        val downCnt = providerHealth.values.count { it.status == ProviderHealthStatus.DOWN }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { viewModel.checkAllProvidersHealth() },
                                enabled = !isCheckingHealth,
                                colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                            ) {
                                Text(if (isCheckingHealth) tr("Checking (${providers.size})...", "جارٍ الفحص (${providers.size})...") else tr("Check All Status (${providers.size})", "فحص حالة الجميع (${providers.size})"), fontSize = 12.sp)
                            }
                            if (downCnt + blockedCnt > 0) {
                                OutlinedButton(onClick = { viewModel.disableDownProviders() }) {
                                    Text(tr("Disable Down (${downCnt + blockedCnt})", "تعطيل المتوقفة (${downCnt + blockedCnt})"), color = GlobeColors.Error, fontSize = 11.sp)
                                }
                            }
                        }
                        if (providerHealth.isNotEmpty()) {
                            Text(
                                text = tr("● $onlineCnt Online   ↻ $movedCnt Domain Changed   ⚠ $blockedCnt Blocked   ✕ $downCnt Down", "● $onlineCnt يعمل   ↻ $movedCnt تغيّر النطاق   ⚠ $blockedCnt محظور   ✕ $downCnt متوقف"),
                                color = GlobeColors.OnSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    // Configured Providers List with Live Health Status, ON/OFF, Test, Delete
                    providers.forEach { p ->
                        HorizontalDivider(color = GlobeColors.OutlineVariant)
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
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, color = GlobeColors.OnSurface, fontWeight = FontWeight.SemiBold)
                                Text("Mode: ${p.extract.mode} • ${p.baseUrl}", color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                health?.let { h ->
                                    val prefix = when (h.status) {
                                        ProviderHealthStatus.ONLINE -> "● "
                                        ProviderHealthStatus.DOMAIN_CHANGED -> "↻ "
                                        ProviderHealthStatus.BLOCKED -> "⚠ "
                                        ProviderHealthStatus.DOWN -> "✕ "
                                        ProviderHealthStatus.CHECKING -> "⏳ "
                                    }
                                    Text(
                                        text = "$prefix${h.detail}",
                                        color = healthColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                testResults[p.id]?.let { res ->
                                    Text(res, color = GlobeColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { viewModel.testProvider(p) }) {
                                    Text(tr("Test", "اختبار"), color = GlobeColors.ElectricCyan, fontSize = 12.sp)
                                }
                                Switch(
                                    checked = p.enabled,
                                    onCheckedChange = { viewModel.toggleProviderEnabled(p.id, it) },
                                    colors = SwitchDefaults.colors(checkedThumbColor = GlobeColors.OnPrimary, checkedTrackColor = GlobeColors.ElectricCyan),
                                )
                                IconButton(onClick = { viewModel.deleteProvider(p.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = GlobeColors.Error)
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // ── SYSTEM ──
        item { SettingsSectionHeader(tr("SYSTEM", "النظام")) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Check for Updates", "التحقق من التحديثات"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                    Text(
                        tr("Installed: v${updateViewModel.installedVersionName} (code ${updateViewModel.installedVersionCode}) • Auto-checks on startup", "المثبّت: v${updateViewModel.installedVersionName} (الرمز ${updateViewModel.installedVersionCode}) • فحص تلقائي عند التشغيل"),
                        color = GlobeColors.OnSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { updateViewModel.checkForUpdate(AppPlatform.MOBILE, silentOnError = false) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                tr("Check for Updates", "فحص التحديثات"),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (updateState is UpdateState.UpdateAvailable || updateState is UpdateState.ReadyToInstall) {
                            OutlinedButton(
                                onClick = updateViewModel::openUpdateDialog,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    tr("Update Now", "تحديث الآن"),
                                    color = Color(0xFFF5C518),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else if (updateState is UpdateState.UpToDate) {
                            OutlinedButton(
                                onClick = { updateViewModel.forceReinstallLatest(AppPlatform.MOBILE) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    tr("Reinstall Latest", "إعادة تثبيت الأحدث"),
                                    color = GlobeColors.ElectricCyan,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    when (val st = updateState) {
                        is UpdateState.Checking -> Text(tr("Checking for updates...", "جارٍ التحقق من التحديثات..."), color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
                        is UpdateState.UpToDate -> Text(tr("You are up to date (v${st.currentVersionName})", "تطبيقك محدّث إلى آخر إصدار (v${st.currentVersionName})"), color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
                        is UpdateState.UpdateAvailable -> Text(tr("New version available: v${st.manifest.versionName}", "يتوفر إصدار جديد: v${st.manifest.versionName}"), color = Color(0xFFF5C518), fontWeight = FontWeight.Bold)
                        is UpdateState.Downloading -> {
                            LinearProgressIndicator(progress = { st.progressPercent / 100f }, modifier = Modifier.fillMaxWidth(), color = GlobeColors.ElectricCyan)
                            Text(tr("Downloading update... ${st.progressPercent}%", "جارٍ تحميل التحديث... ${st.progressPercent}%"), color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
                        }
                        is UpdateState.ReadyToInstall -> Text(tr("Update downloaded — tap Update Now to install.", "تم تحميل التحديث — اضغط تحديث الآن للتثبيت."), color = Color(0xFFF5C518), style = MaterialTheme.typography.bodySmall)
                        is UpdateState.Error -> Text(st.message, color = GlobeColors.Error, style = MaterialTheme.typography.bodySmall)
                        UpdateState.Idle -> Unit
                    }
                }
            }
        }
        item {
            SettingsClickTile(
                title = tr("Clear IMDb & Metadata Cache", "مسح ذاكرة التخزين المؤقت للبيانات"),
                subtitle = tr("Free up local storage and refresh movie info", "تحرير المساحة المحلية وتحديث معلومات الأفلام"),
                onClick = viewModel::clearMetadataCache,
            )
        }
        item {
            SettingsClickTile(
                title = tr("Reset All Settings", "إعادة ضبط جميع الإعدادات"),
                subtitle = tr("Restore default playback, subtitle, and display options", "استعادة إعدادات التشغيل والترجمة والعرض الافتراضية"),
                onClick = viewModel::resetAllSettings,
            )
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr("About Globe IPTV", "حول Globe IPTV"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                    Text(tr("Version ${updateViewModel.installedVersionName} • Author: Gamal Farag", "الإصدار ${updateViewModel.installedVersionName} • المطور: جمال فرج"), color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Text("Android 8.0+ • 1M-Entry FTS5 Engine • Free IMDb / Cinemeta / TVmaze / TMDB", color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun MobileAccountScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val authState by viewModel.authUiState.collectAsStateWithLifecycle()
    val adminUsers by viewModel.adminUsersState.collectAsStateWithLifecycle()
    val providers by viewModel.scraperProviders.collectAsStateWithLifecycle()
    val testResults by viewModel.providerTestResults.collectAsStateWithLifecycle()
    val providerHealth by viewModel.providerHealth.collectAsStateWithLifecycle()
    val isCheckingHealth by viewModel.isCheckingProvidersHealth.collectAsStateWithLifecycle()
    val labState by viewModel.providerLab.collectAsStateWithLifecycle()
    val isPublishingToGitHub by viewModel.isPublishingToGitHub.collectAsStateWithLifecycle()
    val githubPublishStatus by viewModel.githubPublishStatus.collectAsStateWithLifecycle()
    val status by viewModel.statusMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    var isRegisterMode by remember { mutableStateOf(false) }
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var currentPassInput by remember { mutableStateOf("") }
    var newPassInput by remember { mutableStateOf("") }
    var userSearchQuery by remember { mutableStateOf("") }
    var exportNotice by remember { mutableStateOf<String?>(null) }
    var selectedProviderIds by remember(providers) {
        mutableStateOf(providers.map { it.id }.toSet())
    }

    LaunchedEffect(Unit) {
        viewModel.refreshOnlineSession()
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            val jsonOut = viewModel.buildSelectedProvidersFileJson(selectedProviderIds)
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(jsonOut.toByteArray(Charsets.UTF_8))
                }
                true
            }.getOrDefault(false)
            exportNotice = if (ok) {
                val count = if (selectedProviderIds.isEmpty()) providers.size else selectedProviderIds.size
                "✓ Exported providers.json ($count provider(s))"
            } else {
                "Failed to save JSON file"
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack),
        contentPadding = PaddingValues(GlobeMetrics.MobilePagePadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = tr("Account", "الحساب"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = GlobeColors.OnSurface,
            )
            authState.info?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
            }
            authState.error?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, color = GlobeColors.Error, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
            }
            status?.takeIf { it != authState.info }?.let {
                Spacer(Modifier.height(2.dp))
                Text(it, color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
            }
        }

        // ── CLOUD ACCOUNT (PERSONAL OR ADMIN) ──
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (settings.signedInUserName.isNotBlank() && settings.authToken.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = if (settings.isAdminSignedIn) Icons.Default.AdminPanelSettings else Icons.Default.AccountCircle,
                                    contentDescription = null,
                                    tint = if (settings.isAdminSignedIn) Color(0xFFF5C518) else GlobeColors.ElectricCyan,
                                    modifier = Modifier.size(40.dp),
                                )
                                Column {
                                    Text(
                                        text = settings.signedInUserName,
                                        color = GlobeColors.OnSurface,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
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
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            OutlinedButton(onClick = viewModel::signOut) {
                                Text(tr("Sign Out", "تسجيل الخروج"), color = GlobeColors.OnSurface)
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

                        HorizontalDivider(color = GlobeColors.OutlineVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = viewModel::syncCloudNow,
                                enabled = !authState.isBusy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GlobeColors.ElectricCyan,
                                    contentColor = GlobeColors.OnPrimary,
                                ),
                            ) {
                                Text(tr("Sync Cloud Now", "مزامنة السحابة الآن"), fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    showChangePassword = !showChangePassword
                                    localPasswordError = null
                                },
                                enabled = !authState.isBusy,
                            ) {
                                Text(
                                    text = if (showChangePassword) tr("Hide Password", "إخفاء كلمة المرور") else tr("Change Password", "تغيير كلمة المرور"),
                                    color = GlobeColors.ElectricCyan,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        if (showChangePassword) {
                            OutlinedTextField(
                                value = currentPasswordInput,
                                onValueChange = { currentPasswordInput = it; localPasswordError = null },
                                label = { Text(tr("Current Password", "كلمة المرور الحالية")) },
                                singleLine = true,
                                enabled = !authState.isBusy,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = newPasswordInput,
                                onValueChange = { newPasswordInput = it; localPasswordError = null },
                                label = { Text(tr("New Password (min 4 chars)", "كلمة المرور الجديدة (4 أحرف على الأقل)")) },
                                singleLine = true,
                                enabled = !authState.isBusy,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = confirmPasswordInput,
                                onValueChange = { confirmPasswordInput = it; localPasswordError = null },
                                label = { Text(tr("Confirm New Password", "تأكيد كلمة المرور الجديدة")) },
                                singleLine = true,
                                enabled = !authState.isBusy,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            localPasswordError?.let { err ->
                                Text(err, color = GlobeColors.Error, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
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
                                colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                            ) {
                                if (authState.isBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = GlobeColors.OnPrimary, strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(tr("Update Password", "تحديث كلمة المرور"), fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !isRegisterMode,
                                onClick = { isRegisterMode = false },
                                label = { Text(tr("Sign In", "تسجيل الدخول"), fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = GlobeColors.ElectricCyan,
                                    selectedLabelColor = GlobeColors.OnPrimary,
                                ),
                            )
                            FilterChip(
                                selected = isRegisterMode,
                                onClick = { isRegisterMode = true },
                                label = { Text(tr("Create Account", "إنشاء حساب"), fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = GlobeColors.ElectricCyan,
                                    selectedLabelColor = GlobeColors.OnPrimary,
                                ),
                            )
                        }
                        Text(
                            text = if (isRegisterMode) {
                                tr("Create your personal Globe IPTV cloud account.", "أنشئ حسابك السحابي الشخصي في Globe IPTV.")
                            } else {
                                tr("Sign in with your personal account or Admin account (navarisun).", "سجّل الدخول بحسابك الشخصي أو حساب المشرف.")
                            },
                            color = GlobeColors.OnSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedTextField(
                            value = usernameInput,
                            onValueChange = { usernameInput = it },
                            label = { Text(tr("Username", "اسم المستخدم")) },
                            singleLine = true,
                            enabled = !authState.isBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text(tr("Password", "كلمة المرور")) },
                            singleLine = true,
                            enabled = !authState.isBusy,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                if (isRegisterMode) {
                                    viewModel.registerOnline(usernameInput, passwordInput)
                                } else {
                                    viewModel.loginOnline(usernameInput, passwordInput)
                                }
                            },
                            enabled = !authState.isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                        ) {
                            if (authState.isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = GlobeColors.OnPrimary, strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (isRegisterMode) tr("Create Account", "إنشاء حساب") else tr("Sign In", "تسجيل الدخول"), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // ── ADMIN-ONLY CLOUD USER MANAGEMENT (CLOUDFLARE D1) ──
        if (settings.isAdminSignedIn) {
            item { SettingsSectionHeader(tr("ADMIN — CLOUD USERS (CLOUDFLARE D1)", "المشرف — مستخدمو السحابة")) }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = tr("Total Users: ${adminUsers.total}", "إجمالي المستخدمين: ${adminUsers.total}"),
                                color = Color(0xFFF5C518),
                                fontWeight = FontWeight.Black,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            TextButton(onClick = { viewModel.loadAdminUsers(userSearchQuery) }) {
                                Text(tr("Refresh", "تحديث"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = userSearchQuery,
                                onValueChange = { userSearchQuery = it },
                                label = { Text(tr("Search username...", "ابحث باسم المستخدم...")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = { viewModel.loadAdminUsers(userSearchQuery) },
                                colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                            ) {
                                Text(tr("Find", "بحث"), fontWeight = FontWeight.Bold)
                            }
                        }
                        if (adminUsers.isLoading) {
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = GlobeColors.ElectricCyan, modifier = Modifier.size(24.dp))
                            }
                        }
                        adminUsers.error?.let { err ->
                            Text(err, color = GlobeColors.Error, fontSize = 12.sp)
                        }
                        adminUsers.users.forEach { u ->
                            HorizontalDivider(color = GlobeColors.OutlineVariant)
                            val isSelf = u.username.equals(settings.signedInUserName, ignoreCase = true)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(u.username, color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = if (u.isAdmin) "ADMIN" else u.plan.uppercase(),
                                            color = when {
                                                u.isAdmin || u.plan.equals("ultra", ignoreCase = true) -> Color(0xFFF5C518)
                                                u.plan.equals("pro", ignoreCase = true) -> GlobeColors.ElectricCyan
                                                else -> GlobeColors.OnSurfaceVariant
                                            },
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Black,
                                        )
                                    }
                                    val expText = when {
                                        u.isAdmin -> tr("All Features", "جميع المميزات")
                                        u.plan.equals("free", ignoreCase = true) -> tr("2 Providers", "مزوّدان")
                                        u.planExpiresAt <= 0L -> tr("Lifetime", "مدى الحياة")
                                        else -> "Exp: ${java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(u.planExpiresAt))}"
                                    }
                                    Text(
                                        text = "${if (u.isActive) tr("Active", "نشط") else tr("Suspended", "موقوف")} • $expText",
                                        color = if (u.isActive) Color(0xFF4ADE80) else GlobeColors.Error,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                if (!isSelf) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = { viewModel.setAdminUserRole(u.id, !u.isAdmin) }) {
                                            Text(
                                                text = if (u.isAdmin) tr("Set User", "جعله مستخدماً") else tr("Make Admin", "جعله مشرفاً"),
                                                color = Color(0xFFF5C518),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        Switch(
                                            checked = u.isActive,
                                            onCheckedChange = { active -> viewModel.setAdminUserActive(u.id, active) },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = GlobeColors.OnPrimary,
                                                checkedTrackColor = Color(0xFF4ADE80),
                                            ),
                                        )
                                        IconButton(onClick = { viewModel.deleteAdminUser(u.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = GlobeColors.Error)
                                        }
                                    }
                                } else {
                                    Text(tr("(You)", "(أنت)"), color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp)
                                }
                            }
                            if (!isSelf && !u.isAdmin) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    listOf(
                                        Triple("Free", "free", 0),
                                        Triple("Pro 30d", "pro", 30),
                                        Triple("Ultra 30d", "ultra", 30),
                                        Triple("Ultra ∞", "ultra", 0),
                                    ).forEach { (btnLabel, planCode, days) ->
                                        val isCurrent = u.plan.equals(planCode, ignoreCase = true) &&
                                            (planCode == "free" || (days == 0 && u.planExpiresAt <= 0L) || (days > 0 && u.planExpiresAt > 0L))
                                        OutlinedButton(
                                            onClick = { viewModel.adminSetUserPlan(u.id, planCode, days) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(30.dp),
                                        ) {
                                            Text(
                                                text = btnLabel,
                                                fontSize = 10.sp,
                                                fontWeight = if (isCurrent) FontWeight.Black else FontWeight.SemiBold,
                                                color = if (isCurrent) Color(0xFFF5C518) else GlobeColors.ElectricCyan,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── ADMIN-ONLY PROVIDER LAB & JSON FILE EXPORT ──
            item { SettingsSectionHeader(tr("ADMIN — PROVIDER LAB & EXPORT", "المشرف — مختبر المزوّدين والتصدير")) }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(tr("Provider Lab", "مختبر المزوّدين"), color = Color(0xFFF5C518), fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
                                Text(tr("Create, auto-detect, test, and export providers.json", "إنشاء واكتشاف تلقائي واختبار وتصدير providers.json"), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                            }
                            Button(
                                onClick = { viewModel.openProviderLab(null) },
                                colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                            ) {
                                Text(tr("+ New Lab", "+ مزوّد جديد"), fontWeight = FontWeight.Bold)
                            }
                        }

                        if (providers.isNotEmpty()) {
                            HorizontalDivider(color = GlobeColors.OutlineVariant)
                            val allSelected = selectedProviderIds.size == providers.size
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tr("Selected: ${selectedProviderIds.size} / ${providers.size}", "المحدد: ${selectedProviderIds.size} / ${providers.size}"),
                                    color = GlobeColors.ElectricCyan,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                )
                                TextButton(
                                    onClick = {
                                        selectedProviderIds = if (allSelected) emptySet() else providers.map { it.id }.toSet()
                                    },
                                ) {
                                    Text(if (allSelected) tr("Unselect All", "إلغاء تحديد الكل") else tr("Select All", "تحديد الكل"), color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold)
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { viewModel.publishProvidersToGitHub(selectedProviderIds) },
                                    enabled = selectedProviderIds.isNotEmpty() && !isPublishingToGitHub,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50), contentColor = Color.White),
                                ) {
                                    Text(
                                        text = if (isPublishingToGitHub) tr("Publishing...", "جارٍ النشر...") else tr("Publish to GitHub", "نشر على GitHub"),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                    )
                                }
                                Button(
                                    onClick = { exportJsonLauncher.launch("providers.json") },
                                    enabled = selectedProviderIds.isNotEmpty(),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF5C518), contentColor = Color.Black),
                                ) {
                                    Text(tr("Export JSON", "تصدير JSON"), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val jsonOut = viewModel.buildSelectedProvidersFileJson(selectedProviderIds)
                                        clipboardManager.setText(AnnotatedString(jsonOut))
                                        exportNotice = "✓ Copied JSON (${selectedProviderIds.size} provider(s))"
                                    },
                                    enabled = selectedProviderIds.isNotEmpty(),
                                ) {
                                    Text(tr("Copy", "نسخ"), color = GlobeColors.ElectricCyan, fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val jsonOut = viewModel.buildSelectedProvidersFileJson(selectedProviderIds)
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/json"
                                            putExtra(Intent.EXTRA_SUBJECT, "providers.json")
                                            putExtra(Intent.EXTRA_TEXT, jsonOut)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Share providers.json"))
                                    },
                                    enabled = selectedProviderIds.isNotEmpty(),
                                ) {
                                    Text(tr("Share", "مشاركة"), color = GlobeColors.OnSurface, fontSize = 12.sp)
                                }
                            }

                            githubPublishStatus?.let { msg ->
                                Text(
                                    text = msg,
                                    color = if (msg.startsWith("✓")) Color(0xFF4ADE80) else GlobeColors.Error,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            exportNotice?.let { msg ->
                                Text(msg, color = GlobeColors.ElectricCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }

                            providers.forEach { p ->
                                HorizontalDivider(color = GlobeColors.OutlineVariant)
                                val isChecked = p.id in selectedProviderIds
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { checked ->
                                                selectedProviderIds = if (checked) selectedProviderIds + p.id else selectedProviderIds - p.id
                                            },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = GlobeColors.ElectricCyan,
                                                checkmarkColor = GlobeColors.OnPrimary,
                                            ),
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(p.name, color = GlobeColors.OnSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Mode: ${p.extract.mode} • ${p.baseUrl}", color = GlobeColors.OnSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            providerHealth[p.id]?.let { h ->
                                                val hc = when (h.status) {
                                                    ProviderHealthStatus.ONLINE -> Color(0xFF4CAF50)
                                                    ProviderHealthStatus.DOMAIN_CHANGED -> Color(0xFFFFB300)
                                                    ProviderHealthStatus.BLOCKED -> Color(0xFFFF7043)
                                                    ProviderHealthStatus.DOWN -> GlobeColors.Error
                                                    ProviderHealthStatus.CHECKING -> GlobeColors.ElectricCyan
                                                }
                                                Text(h.detail, color = hc, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            testResults[p.id]?.let { res ->
                                                Text(res, color = GlobeColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = { viewModel.openProviderLab(p) }) {
                                            Text(tr("Lab", "مختبر"), color = Color(0xFFF5C518), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                        TextButton(onClick = { viewModel.testProvider(p) }) {
                                            Text(tr("Test", "اختبار"), color = GlobeColors.ElectricCyan, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(tr("No providers yet. Tap '+ New Lab' to build one.", "لا يوجد مزوّدون بعد. اضغط «+ مزوّد جديد» لإنشاء واحد."), color = GlobeColors.OnSurfaceVariant, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // ── CHANGE PASSWORD (ANY SIGNED-IN CLOUD USER) ──
        if (settings.authToken.isNotBlank()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(tr("Change Account Password", "تغيير كلمة مرور الحساب"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = currentPassInput,
                            onValueChange = { currentPassInput = it },
                            label = { Text(tr("Current Password", "كلمة المرور الحالية")) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = newPassInput,
                            onValueChange = { newPassInput = it },
                            label = { Text(tr("New Password (min 4 chars)", "كلمة المرور الجديدة (4 أحرف على الأقل)")) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                viewModel.changeOnlinePassword(currentPassInput, newPassInput)
                                currentPassInput = ""
                                newPassInput = ""
                            },
                            enabled = !authState.isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.SurfaceContainerHigh, contentColor = GlobeColors.ElectricCyan),
                        ) {
                            Text(tr("Update Password", "تحديث كلمة المرور"))
                        }
                    }
                }
            }
        }
    }

    if (settings.isAdminSignedIn && labState.isOpen) {
        ProviderLabDialog(
            state = labState,
            viewModel = viewModel,
        )
    }
}

@Composable
private fun ProviderLabDialog(
    state: ProviderLabUiState,
    viewModel: SettingsViewModel,
) {
    val clipboard = LocalClipboardManager.current
    var copyFeedback by remember { mutableStateOf<String?>(null) }
    val draft = state.draft
    val modes = listOf("webview_sniffer", "css", "stremio_addon", "json_api", "archive_org")

    AlertDialog(
        onDismissRequest = viewModel::closeProviderLab,
        containerColor = GlobeColors.SurfaceContainer,
        title = {
            Text(
                tr("Admin Provider Lab & Auto-Detector", "مختبر المزوّدين والاكتشاف التلقائي"),
                color = GlobeColors.ElectricCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 1. Auto-Detector
                Text(tr("1. Auto-Detect Site", "1. اكتشاف الموقع تلقائياً"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                OutlinedTextField(
                    value = state.autoDetectUrl,
                    onValueChange = { viewModel.updateLabInputs(autoDetectUrl = it) },
                    label = { Text(tr("Site / Search / Embed URL", "رابط الموقع / البحث / التضمين")) },
                    placeholder = { Text("https://site.com/?s=Dune or https://vidsrc.to/embed/movie/tt1160419") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = viewModel::runLabAutoDetect,
                    enabled = !state.isRunning,
                    colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = GlobeColors.OnPrimary)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(tr("Auto-Detect Selectors, Regex & Mode", "اكتشاف المحددات والنمط تلقائياً"), fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(color = GlobeColors.OutlineVariant)

                // 2. Test Target
                Text(tr("2. Live Test Target", "2. هدف الاختبار المباشر"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.testTitle,
                        onValueChange = { viewModel.updateLabInputs(testTitle = it) },
                        label = { Text(tr("Title", "العنوان")) },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f),
                    )
                    OutlinedTextField(
                        value = state.testYear,
                        onValueChange = { viewModel.updateLabInputs(testYear = it) },
                        label = { Text(tr("Year", "السنة")) },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = state.testImdbId,
                        onValueChange = { viewModel.updateLabInputs(testImdbId = it) },
                        label = { Text("IMDb ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = state.testIsSeries,
                        onClick = { viewModel.updateLabInputs(testIsSeries = !state.testIsSeries) },
                        label = { Text(if (state.testIsSeries) tr("Series", "مسلسل") else tr("Movie", "فيلم")) },
                    )
                }
                if (state.testIsSeries) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = state.testSeason,
                            onValueChange = { viewModel.updateLabInputs(testSeason = it) },
                            label = { Text(tr("Season", "الموسم")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = state.testEpisode,
                            onValueChange = { viewModel.updateLabInputs(testEpisode = it) },
                            label = { Text(tr("Episode", "الحلقة")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Button(
                    onClick = viewModel::runLabDiagnostic,
                    enabled = !state.isRunning,
                    colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.SurfaceContainerHigh, contentColor = GlobeColors.ElectricCyan),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(tr("Run Step-by-Step Diagnostic Trace", "تشغيل الفحص التشخيصي خطوة بخطوة"), fontWeight = FontWeight.Bold)
                }

                // 3. Diagnostic Trace Output
                state.statusNote?.let { note ->
                    Text(note, color = GlobeColors.ElectricCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                state.report?.let { rep ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(GlobeColors.NearBlack)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rep.steps.forEach { st ->
                            val badgeColor = when (st.status) {
                                "OK" -> GlobeColors.ElectricCyan
                                "WARN" -> Color(0xFFF5C518)
                                "FAIL" -> GlobeColors.Error
                                else -> GlobeColors.OnSurfaceVariant
                            }
                            Column {
                                Text("[${st.status}] ${st.step}", color = badgeColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(st.detail, color = GlobeColors.OnSurface, fontSize = 11.sp)
                            }
                        }
                    }
                }

                HorizontalDivider(color = GlobeColors.OutlineVariant)

                // 4. Live Config Editor
                Text(tr("3. Provider Config Editor", "3. محرر إعدادات المزوّد"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(modes) { m ->
                        FilterChip(
                            selected = draft.extract.mode.equals(m, ignoreCase = true),
                            onClick = { viewModel.updateLabDraft { it.copy(extract = it.extract.copy(mode = m)) } },
                            label = { Text(m, fontSize = 11.sp) },
                        )
                    }
                }
                Text(
                    "Categories (first selected = primary priority)",
                    color = GlobeColors.OnSurfaceVariant,
                    fontSize = 11.sp,
                )
                val categoryOptions = listOf("all", "global", "arabic", "korean", "indian", "turkish", "anime", "kids")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categoryOptions) { cat ->
                        val selected = draft.categories.any { it.equals(cat, ignoreCase = true) }
                        FilterChip(
                            selected = selected,
                            onClick = {
                                viewModel.updateLabDraft { current ->
                                    val next = if (cat == "all") {
                                        listOf("all")
                                    } else {
                                        val withoutAll = current.categories.filterNot { it.equals("all", ignoreCase = true) }
                                        if (withoutAll.any { it.equals(cat, ignoreCase = true) }) {
                                            withoutAll.filterNot { it.equals(cat, ignoreCase = true) }.ifEmpty { listOf("all") }
                                        } else {
                                            withoutAll + cat
                                        }
                                    }
                                    current.copy(categories = next)
                                }
                            },
                            label = { Text(cat, fontSize = 11.sp) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft.id,
                        onValueChange = { v -> viewModel.updateLabDraft { it.copy(id = v) } },
                        label = { Text("ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draft.name,
                        onValueChange = { v -> viewModel.updateLabDraft { it.copy(name = v) } },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = draft.baseUrl,
                    onValueChange = { v -> viewModel.updateLabDraft { it.copy(baseUrl = v) } },
                    label = { Text("baseUrl") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = draft.search.urlTemplate,
                    onValueChange = { v -> viewModel.updateLabDraft { it.copy(search = it.search.copy(urlTemplate = v)) } },
                    label = { Text("search.urlTemplate") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = draft.search.resultSelector,
                    onValueChange = { v -> viewModel.updateLabDraft { it.copy(search = it.search.copy(resultSelector = v)) } },
                    label = { Text("search.resultSelector") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = draft.extract.streamSelector,
                    onValueChange = { v -> viewModel.updateLabDraft { it.copy(extract = it.extract.copy(streamSelector = v)) } },
                    label = { Text("extract.streamSelector") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = draft.extract.regexFallback.orEmpty(),
                    onValueChange = { v -> viewModel.updateLabDraft { it.copy(extract = it.extract.copy(regexFallback = v.ifBlank { null })) } },
                    label = { Text("extract.regexFallback") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                HorizontalDivider(color = GlobeColors.OutlineVariant)

                // 5. Generated JSON Ready for providers.json
                Text(tr("4. Generated JSON (Ready for providers.json)", "4. ملف JSON الناتج (جاهز لـ providers.json)"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(GlobeColors.NearBlack)
                        .padding(10.dp),
                ) {
                    Text(
                        text = state.generatedJson,
                        color = GlobeColors.ElectricCyan,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(state.generatedJson))
                            copyFeedback = "✓ Copied Provider JSON object!"
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(tr("Copy Provider JSON", "نسخ JSON المزوّد"), color = GlobeColors.ElectricCyan, fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(viewModel.buildFullProvidersFileJson()))
                            copyFeedback = "✓ Copied full providers.json!"
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(tr("Copy Full File", "نسخ الملف بالكامل"), color = GlobeColors.OnSurface, fontSize = 11.sp)
                    }
                }
                copyFeedback?.let { fb ->
                    Text(fb, color = GlobeColors.ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = viewModel::saveLabDraft,
                colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
            ) {
                Text(tr("Save Provider", "حفظ المزوّد"), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::closeProviderLab) {
                Text(tr("Close", "إغلاق"), color = GlobeColors.OnSurface)
            }
        },
    )
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        color = GlobeColors.ElectricCyan,
        fontSize = 12.sp,
        fontWeight = FontWeight.Black,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp),
    )
}

@Composable
private fun SettingsCheckTile(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(title, color = GlobeColors.OnSurface, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Checkbox(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = CheckboxDefaults.colors(
                    checkedColor = GlobeColors.ElectricCyan,
                    checkmarkColor = GlobeColors.OnPrimary,
                    uncheckedColor = GlobeColors.OnSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun SettingsClickTile(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(title, color = GlobeColors.OnSurface, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SettingsCardTile(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = GlobeColors.OnSurface, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = GlobeColors.OnSurface, fontWeight = FontWeight.Medium)
            Text(subtitle, color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = GlobeColors.OnPrimary, checkedTrackColor = GlobeColors.ElectricCyan),
        )
    }
}

@Composable
private fun MobileUpdateDialog(
    state: UpdateState,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val manifest = when (state) {
        is UpdateState.UpdateAvailable -> state.manifest
        is UpdateState.Downloading -> state.manifest
        is UpdateState.ReadyToInstall -> state.manifest
        else -> null
    } ?: return

    AlertDialog(
        onDismissRequest = { if (!manifest.forceUpdate) onDismiss() },
        containerColor = GlobeColors.SurfaceContainer,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = Color(0xFFF5C518))
                Text(tr("Update Available — v${manifest.versionName}", "يتوفر تحديث — v${manifest.versionName}"), color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val notes = manifest.changelogAr.ifBlank { manifest.changelogEn }
                if (notes.isNotBlank()) {
                    Text(notes, color = GlobeColors.OnSurfaceVariant)
                }
                if (state is UpdateState.Downloading) {
                    LinearProgressIndicator(
                        progress = { state.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = GlobeColors.ElectricCyan,
                    )
                    Text(tr("Downloading APK... ${state.progressPercent}%", "جارٍ تحميل التحديث... ${state.progressPercent}%"), color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
                }
                if (state is UpdateState.ReadyToInstall) {
                    Text(tr("Download complete! Tap Install Now to update without losing your data.", "اكتمل التحميل! اضغط «تثبيت الآن» للتحديث دون فقدان بياناتك."), color = GlobeColors.ElectricCyan)
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateState.UpdateAvailable -> {
                    Button(
                        onClick = onDownload,
                        colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                    ) {
                        Text(tr("Update Now", "تحديث الآن"), fontWeight = FontWeight.Bold)
                    }
                }
                is UpdateState.ReadyToInstall -> {
                    Button(
                        onClick = onInstall,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF5C518), contentColor = Color(0xFF0A0A0F)),
                    ) {
                        Text(tr("Install Now", "تثبيت الآن"), fontWeight = FontWeight.Black)
                    }
                }
                else -> Unit
            }
        },
        dismissButton = {
            if (!manifest.forceUpdate && state !is UpdateState.Downloading) {
                TextButton(onClick = onDismiss) {
                    Text(tr("Later", "لاحقاً"), color = GlobeColors.OnSurfaceVariant)
                }
            }
        },
    )
}

@Composable
private fun MobileAdultPinScreen(
    viewModel: AdultPinViewModel = hiltViewModel(),
) {
    val unlocked by viewModel.isUnlocked.collectAsStateWithLifecycle()
    val digits by viewModel.enteredDigits.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = if (unlocked) tr("Adult Section Unlocked", "تم فتح القسم المحمي") else if (viewModel.isPinConfigured) tr("Enter 4-Digit PIN", "أدخل الرمز السري (4 أرقام)") else tr("Create 4-Digit PIN", "أنشئ رمزاً سرياً (4 أرقام)"),
            style = MaterialTheme.typography.titleLarge,
            color = GlobeColors.OnSurface,
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(4) { idx ->
                Box(
                    modifier = Modifier
                        .size(16.dp)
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
            Button(
                onClick = viewModel::lock,
                colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
            ) {
                Text(tr("Lock Adult Section", "قفل القسم المحمي"))
            }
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
                            colors = ButtonDefaults.buttonColors(
                            containerColor = GlobeColors.SurfaceContainerHigh,
                            contentColor = GlobeColors.OnSurface,
                        ),
                            modifier = Modifier.size(64.dp),
                        ) {
                            Text(ch.toString(), color = GlobeColors.OnSurface)
                        }
                    }
                }
            }
        }
    }
}
