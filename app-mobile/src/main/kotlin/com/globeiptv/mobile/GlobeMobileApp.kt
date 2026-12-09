package com.globeiptv.mobile

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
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
import com.globeiptv.core.designsystem.LtrTemporalBox
import com.globeiptv.core.model.AppLanguage
import com.globeiptv.core.model.CastMember
import com.globeiptv.core.model.DiscoveryItem
import com.globeiptv.core.updater.AppPlatform
import com.globeiptv.core.updater.UpdateState
import com.globeiptv.feature.catalog.DetailViewModel
import com.globeiptv.feature.catalog.FavoritesViewModel
import com.globeiptv.feature.catalog.HomeTab
import com.globeiptv.feature.catalog.HomeViewModel
import com.globeiptv.feature.catalog.SearchViewModel
import com.globeiptv.feature.player.PlayerViewModel
import com.globeiptv.feature.playlists.PlaylistsViewModel
import com.globeiptv.feature.settings.AdultPinViewModel
import com.globeiptv.feature.settings.SettingsViewModel
import com.globeiptv.feature.settings.UpdateViewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class GlobeMobileApp : Application(), SingletonImageLoader.Factory {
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = GlobeMobileColorScheme) {
                GlobeMobileRoot()
            }
        }
    }
}

@Composable
private fun GlobeMobileRoot(
    updateViewModel: UpdateViewModel = hiltViewModel(),
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: "home"
    val showBottomBar = currentRoute in setOf("home", "favorites", "search", "playlists", "settings")
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    val showUpdateDialog by updateViewModel.showDialog.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        updateViewModel.checkForUpdate(AppPlatform.MOBILE, silentOnError = true)
    }

    if (showUpdateDialog) {
        MobileUpdateDialog(
            state = updateState,
            onDownload = updateViewModel::startDownload,
            onInstall = updateViewModel::installDownloadedApk,
            onDismiss = updateViewModel::dismissDialog,
        )
    }

    Scaffold(
        containerColor = GlobeColors.NearBlack,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = GlobeColors.SurfaceContainer) {
                    val items = listOf(
                        Triple("home", stringResource(R.string.nav_home), Icons.Default.Home),
                        Triple("favorites", stringResource(R.string.nav_favorites), Icons.Default.Favorite),
                        Triple("search", stringResource(R.string.nav_search), Icons.Default.Search),
                        Triple("playlists", stringResource(R.string.nav_playlists), Icons.AutoMirrored.Filled.PlaylistPlay),
                        Triple("settings", stringResource(R.string.nav_settings), Icons.Default.Settings),
                    )
                    items.forEach { (route, label, icon) ->
                        NavigationBarItem(
                            selected = currentRoute == route,
                            onClick = {
                                navController.navigate(route) {
                                    launchSingleTop = true
                                    popUpTo("home") { saveState = true }
                                    restoreState = true
                                }
                            },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = GlobeColors.ElectricCyan,
                                selectedTextColor = GlobeColors.ElectricCyan,
                                unselectedIconColor = GlobeColors.OnSurfaceVariant,
                                unselectedTextColor = GlobeColors.OnSurfaceVariant,
                                indicatorColor = GlobeColors.PrimaryContainer,
                            ),
                        )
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
                    updateState = updateState,
                    onOpenUpdateDialog = updateViewModel::openUpdateDialog,
                    onOpenDetail = { id -> navController.navigate("detail/$id") },
                    onOpenDiscoveryDetail = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
                    onOpenPlayer = { id -> navController.navigate("player/$id") },
                    onOpenPlaylists = { navController.navigate("playlists") },
                )
            }
            composable("favorites") {
                MobileFavoritesScreen(
                    onOpenEntry = { id -> navController.navigate("detail/$id") },
                    onOpenDiscovery = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
                )
            }
            composable("search") {
                MobileSearchScreen(onOpenDetail = { id -> navController.navigate("detail/$id") })
            }
            composable("playlists") {
                MobilePlaylistsScreen()
            }
            composable("settings") {
                MobileSettingsScreen(
                    updateViewModel = updateViewModel,
                    onOpenAdultPin = { navController.navigate("adult") },
                )
            }
            composable("adult") {
                MobileAdultPinScreen()
            }
            composable(
                route = "detail/{entryId}",
                arguments = listOf(navArgument("entryId") { type = NavType.LongType }),
            ) { entry ->
                val id = entry.arguments?.getLong("entryId") ?: return@composable
                MobileDetailScreen(
                    entryId = id,
                    discoveryId = null,
                    onPlayEntry = { playId -> navController.navigate("player/$playId") },
                    onPlayDirectUrl = { title, url ->
                        navController.navigate("player_url?title=${Uri.encode(title)}&url=${Uri.encode(url)}")
                    },
                    onOpenDiscoveryDetail = { discId -> navController.navigate("discover_detail/${Uri.encode(discId)}") },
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
                    onPlayEntry = { playId -> navController.navigate("player/$playId") },
                    onPlayDirectUrl = { title, url ->
                        navController.navigate("player_url?title=${Uri.encode(title)}&url=${Uri.encode(url)}")
                    },
                    onOpenDiscoveryDetail = { nextDiscId -> navController.navigate("discover_detail/${Uri.encode(nextDiscId)}") },
                )
            }
            composable(
                route = "player/{entryId}",
                arguments = listOf(navArgument("entryId") { type = NavType.LongType }),
            ) { entry ->
                val id = entry.arguments?.getLong("entryId") ?: return@composable
                MobilePlayerScreen(entryId = id, directTitle = null, directUrl = null)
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
                MobilePlayerScreen(entryId = null, directTitle = title, directUrl = url)
            }
        }
    }
}

@Composable
private fun MobileHomeScreen(
    updateState: UpdateState,
    onOpenUpdateDialog: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    onOpenDiscoveryDetail: (String) -> Unit,
    onOpenPlayer: (Long) -> Unit,
    onOpenPlaylists: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tabs = listOf(
        HomeTab.ALL to stringResource(R.string.tab_all),
        HomeTab.MOVIES to stringResource(R.string.tab_movies),
        HomeTab.TV_SERIES to stringResource(R.string.tab_series),
        HomeTab.KOREAN_DRAMA to stringResource(R.string.tab_kdrama),
        HomeTab.KIDS_ANIMATION to stringResource(R.string.tab_kids),
        HomeTab.LIVE_TV to stringResource(R.string.tab_live),
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack),
        contentPadding = PaddingValues(GlobeMetrics.MobilePagePadding),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Brand Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "GLOBE IPTV",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = GlobeColors.ElectricCyan,
                    )
                    Text(
                        text = "${state.playlists.size} M3U • Free Live Catalog",
                        style = MaterialTheme.typography.bodySmall,
                        color = GlobeColors.OnSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (updateState is UpdateState.UpdateAvailable || updateState is UpdateState.Downloading || updateState is UpdateState.ReadyToInstall) {
                        Button(
                            onClick = onOpenUpdateDialog,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFF5C518),
                                contentColor = Color(0xFF0A0A0F),
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = "Update", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = when (updateState) {
                                    is UpdateState.Downloading -> "${updateState.progressPercent}%"
                                    is UpdateState.ReadyToInstall -> "Install"
                                    else -> "Update"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                            )
                        }
                    }
                    IconButton(onClick = viewModel::refreshDiscovery) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = GlobeColors.ElectricCyan)
                    }
                }
            }
        }

        // Category Tabs (All / Movies / TV Series / Korean Drama / Kids / Live TV)
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Text("Loading Movies, Series, K-Drama & Kids...", color = GlobeColors.OnSurfaceVariant)
                    }
                }
            }
        }

        when (state.selectedTab) {
            HomeTab.ALL -> {
                val featured = state.discovery.movies.firstOrNull() ?: state.discovery.series.firstOrNull()
                if (featured != null) {
                    item {
                        MobileFeaturedHeroCard(
                            item = featured,
                            onClick = { onOpenDiscoveryDetail(featured.id) },
                        )
                    }
                }
                if (state.livePreview.isNotEmpty()) {
                    item { SectionRow(stringResource(R.string.tab_live), state.livePreview, onClick = { onOpenPlayer(it.id) }) }
                }
                if (state.discovery.movies.isNotEmpty()) {
                    item {
                        DiscoverySectionRow(
                            title = stringResource(R.string.tab_movies),
                            itemsList = state.discovery.movies,
                            onClick = { onOpenDiscoveryDetail(it.id) },
                        )
                    }
                }
                if (state.discovery.series.isNotEmpty()) {
                    item {
                        DiscoverySectionRow(
                            title = stringResource(R.string.tab_series),
                            itemsList = state.discovery.series,
                            onClick = { onOpenDiscoveryDetail(it.id) },
                        )
                    }
                }
                if (state.discovery.koreanDrama.isNotEmpty()) {
                    item {
                        DiscoverySectionRow(
                            title = stringResource(R.string.tab_kdrama),
                            itemsList = state.discovery.koreanDrama,
                            onClick = { onOpenDiscoveryDetail(it.id) },
                        )
                    }
                }
                if (state.discovery.kidsAnimation.isNotEmpty()) {
                    item {
                        DiscoverySectionRow(
                            title = stringResource(R.string.tab_kids),
                            itemsList = state.discovery.kidsAnimation,
                            onClick = { onOpenDiscoveryDetail(it.id) },
                        )
                    }
                }
                if (state.moviesPreview.isNotEmpty()) {
                    item { SectionRow("My M3U Movies", state.moviesPreview, onClick = { onOpenDetail(it.id) }) }
                }
            }

            HomeTab.MOVIES -> {
                val rows = state.discovery.movies.chunked(3)
                items(rows) { rowItems ->
                    MobileDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                }
            }

            HomeTab.TV_SERIES -> {
                val rows = state.discovery.series.chunked(3)
                items(rows) { rowItems ->
                    MobileDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                }
            }

            HomeTab.KOREAN_DRAMA -> {
                val rows = state.discovery.koreanDrama.chunked(3)
                items(rows) { rowItems ->
                    MobileDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                }
            }

            HomeTab.KIDS_ANIMATION -> {
                val rows = state.discovery.kidsAnimation.chunked(3)
                items(rows) { rowItems ->
                    MobileDiscoveryGridRow(rowItems, onClick = { onOpenDiscoveryDetail(it.id) })
                }
            }

            HomeTab.LIVE_TV -> {
                if (state.livePreview.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer),
                            shape = RoundedCornerShape(GlobeMetrics.CardCornerRadius),
                        ) {
                            Column(Modifier.padding(20.dp)) {
                                Text("No M3U Live Channels yet", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Add your M3U / M3U8 subscription in the Playlists tab to watch Live TV channels.",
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
                                    Text("Open Playlists")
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
                                Text("LIVE", color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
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
                text = "FEATURED",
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
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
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
            label = { Text("Search 1M+ channels, movies, series...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    }
}

@Composable
private fun MobileDetailScreen(
    entryId: Long?,
    discoveryId: String?,
    onPlayEntry: (Long) -> Unit,
    onPlayDirectUrl: (String, String) -> Unit,
    onOpenDiscoveryDetail: (String) -> Unit,
    viewModel: DetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(entryId, discoveryId) {
        if (entryId != null) {
            viewModel.loadEntry(entryId)
        } else if (discoveryId != null) {
            viewModel.loadDiscoveryItem(discoveryId)
        }
    }
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val title = state.metadata?.displayTitle ?: state.entry?.title ?: state.discoveryItem?.title.orEmpty()
    val posterUrl = state.metadata?.posterUrl ?: state.discoveryItem?.posterUrl ?: state.entry?.logoUrl

    fun openTrailer() {
        val ytId = state.metadata?.trailerYoutubeId
        val uri = if (!ytId.isNullOrBlank()) {
            Uri.parse("https://www.youtube.com/watch?v=$ytId")
        } else {
            val q = Uri.encode("$title ${state.metadata?.year ?: ""} official trailer".trim())
            Uri.parse("https://www.youtube.com/results?search_query=$q")
        }
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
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
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (ratingVal != null) {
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
                        state.metadata?.imdbId?.takeIf { it.isNotBlank() }?.let { imdb ->
                            Text(imdb, color = GlobeColors.ElectricCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                    state.metadata?.attribution?.takeIf { it.isNotBlank() }?.let { attr ->
                        Text(attr, style = MaterialTheme.typography.labelSmall, color = GlobeColors.OnSurfaceVariant)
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
                Text("Director: $dir", color = GlobeColors.OnSurface, style = MaterialTheme.typography.bodySmall)
            }
            if (!state.metadata?.cast.isNullOrEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Cast: ${state.metadata!!.cast.joinToString(", ")}", color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            state.metadata?.awards?.takeIf { it.isNotBlank() }?.let { awards ->
                Spacer(Modifier.height(4.dp))
                Text("Awards: $awards", color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val entry = state.entry
                val firstStream = state.streamCandidates.firstOrNull()
                if (entry != null || firstStream != null) {
                    item {
                        Button(
                            onClick = {
                                if (entry != null) {
                                    onPlayEntry(entry.id)
                                } else if (firstStream != null) {
                                    onPlayDirectUrl(title, firstStream.streamUrl)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GlobeColors.ElectricCyan,
                                contentColor = GlobeColors.OnPrimary,
                            ),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Watch")
                        }
                    }
                }
                item {
                    Button(
                        onClick = ::openTrailer,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE50914), contentColor = Color.White),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Trailer")
                    }
                }
                item {
                    Button(
                        onClick = { viewModel.resolveScraperSources() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlobeColors.SurfaceContainerHigh,
                            contentColor = GlobeColors.OnSurface,
                        ),
                    ) {
                        Text(if (state.isResolvingScrapers) "Searching..." else "JSON Sources")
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
                        Text(if (state.isFavorite) "Saved" else "Favorite", color = GlobeColors.OnSurface)
                    }
                }
                item {
                    OutlinedButton(onClick = viewModel::toggleWatched) {
                        Text(
                            text = if (state.isWatched) "✓ Watched" else "Mark Watched",
                            color = if (state.isWatched) GlobeColors.ElectricCyan else GlobeColors.OnSurface,
                            fontWeight = if (state.isWatched) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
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
                    title = "More in this Series",
                    itemsList = state.franchiseItems,
                    onClick = { onOpenDiscoveryDetail(it.id) },
                )
            }
        }
        // More Like This Section (Same Genre & Similar Titles)
        if (state.similarItems.isNotEmpty()) {
            item {
                DiscoverySectionRow(
                    title = "More Like This",
                    itemsList = state.similarItems,
                    onClick = { onOpenDiscoveryDetail(it.id) },
                )
            }
        }
        if (state.providerStatusNotes.isNotEmpty()) {
            items(state.providerStatusNotes) { note ->
                Text(note, color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        items(state.streamCandidates) { candidate ->
            Card(
                colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (candidate.isDirectM3u && state.entry != null) {
                            onPlayEntry(state.entry!!.id)
                        } else {
                            onPlayDirectUrl(title, candidate.streamUrl)
                        }
                    },
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(candidate.sourceName, color = GlobeColors.ElectricCyan, fontWeight = FontWeight.SemiBold)
                    Text(candidate.streamUrl, maxLines = 1, overflow = TextOverflow.Ellipsis, color = GlobeColors.OnSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun MobileCastingRow(members: List<CastMember>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Casting", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = GlobeColors.OnSurface)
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

@Composable
private fun MobilePlayerScreen(
    entryId: Long?,
    directTitle: String?,
    directUrl: String?,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    LaunchedEffect(entryId, directUrl) {
        if (entryId != null) {
            viewModel.playEntry(entryId)
        } else if (!directUrl.isNullOrBlank()) {
            viewModel.playDirectUrl(title = directTitle.orEmpty(), streamUrl = directUrl)
        }
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.saveProgressAndStop() }
    }
    val state by viewModel.playbackState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = viewModel.controller.getOrCreatePlayer()
                        useController = true
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            if (state.isBuffering) {
                CircularProgressIndicator(
                    color = GlobeColors.ElectricCyan,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        LtrTemporalBox(
            modifier = Modifier
                .fillMaxWidth()
                .background(GlobeColors.SurfaceContainer)
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(state.title, color = GlobeColors.OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (state.isLive) {
                    Text("LIVE", color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold)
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
            Text("M3U / M3U8 Subscriptions", style = MaterialTheme.typography.titleLarge, color = GlobeColors.OnSurface)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Playlist Name") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("M3U / M3U8 URL") }, modifier = Modifier.fillMaxWidth())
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
                Text("Add & Import Playlist")
            }
            progress?.let { p ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (p.errorMessage != null) "Error: ${p.errorMessage}" else "Imported ${p.insertedCount} entries",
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
                        Text("${pl.entryCount} entries", color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = { viewModel.refreshPlaylist(pl) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlobeColors.SurfaceContainerHigh,
                            contentColor = GlobeColors.OnSurface,
                        ),
                    ) {
                        Text("Refresh")
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileFavoritesScreen(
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
            Text(
                text = stringResource(R.string.nav_favorites),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = GlobeColors.ElectricCyan,
            )
            Text(
                text = "${favorites.size} saved title(s)",
                style = MaterialTheme.typography.bodySmall,
                color = GlobeColors.OnSurfaceVariant,
            )
        }
        if (favorites.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                    Column(Modifier.padding(20.dp)) {
                        Text("No favorites yet", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Tap the Favorite button on any Movie, TV Series, K-Drama, Kids title, or Channel to save it here.",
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
    onOpenAdultPin: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isAdultUnlocked by viewModel.isAdultUnlocked.collectAsStateWithLifecycle()
    val providers by viewModel.scraperProviders.collectAsStateWithLifecycle()
    val status by viewModel.statusMessage.collectAsStateWithLifecycle()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    var tmdbKey by remember(settings.optionalTmdbApiKey) { mutableStateOf(settings.optionalTmdbApiKey) }
    var omdbKey by remember(settings.optionalOmdbApiKey) { mutableStateOf(settings.optionalOmdbApiKey) }
    var userNameInput by remember(settings.signedInUserName) { mutableStateOf(settings.signedInUserName) }
    var providersJson by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(GlobeColors.NearBlack),
        contentPadding = PaddingValues(GlobeMetrics.MobilePagePadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.nav_settings),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = GlobeColors.ElectricCyan,
            )
            status?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
            }
        }

        // User Account / Profile (keeps Favorites & Watched synced locally)
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("User Profile / Account", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                    if (settings.signedInUserName.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("Signed in as ${settings.signedInUserName}", color = GlobeColors.ElectricCyan, fontWeight = FontWeight.Bold)
                                Text("Favorites & Watched history saved", color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton(onClick = viewModel::signOut) {
                                Text("Sign Out", color = GlobeColors.OnSurface)
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = userNameInput,
                            onValueChange = { userNameInput = it },
                            label = { Text("Enter your name or email") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = { viewModel.signIn(userNameInput) },
                            colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                        ) {
                            Text("Sign In")
                        }
                    }
                }
            }
        }

        // Language
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Language / اللغة", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            AppLanguage.SYSTEM to "System",
                            AppLanguage.ARABIC to "العربية",
                            AppLanguage.ENGLISH to "English",
                        ).forEach { (lang, label) ->
                            FilterChip(
                                selected = settings.language == lang,
                                onClick = { viewModel.setLanguage(lang) },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = GlobeColors.ElectricCyan,
                                    selectedLabelColor = GlobeColors.OnPrimary,
                                ),
                            )
                        }
                    }
                }
            }
        }

        // Playback & IMDb
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("IMDb Metadata & Playback", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                    SettingsToggleRow(
                        title = "Auto IMDb Rating & Info",
                        subtitle = "Fetch IMDb ratings, cast, director & awards via free Cinemeta",
                        checked = settings.imdbEnrichmentEnabled,
                        onCheckedChange = viewModel::setImdbEnrichment,
                    )
                    SettingsToggleRow(
                        title = "Hide Watched Movies & Series",
                        subtitle = "Automatically hide titles you already watched from all lists",
                        checked = settings.hideWatchedItems,
                        onCheckedChange = viewModel::setHideWatchedItems,
                    )
                    SettingsToggleRow(
                        title = "Auto-Resume Playback",
                        subtitle = "Continue movies & episodes where you left off",
                        checked = settings.autoResumePlayback,
                        onCheckedChange = viewModel::setAutoResume,
                    )
                    SettingsToggleRow(
                        title = "Android 8 Low-RAM Buffer (12 MB)",
                        subtitle = "Prevents OOM crashes on 1-2 GB RAM TV boxes & phones",
                        checked = settings.lowRamBufferMode,
                        onCheckedChange = viewModel::setLowRamBuffer,
                    )
                    OutlinedButton(onClick = viewModel::clearMetadataCache) {
                        Text("Clear IMDb & Metadata Cache", color = GlobeColors.ElectricCyan)
                    }
                }
            }
        }

        // Adult PIN Lock
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Adult Section PIN Lock", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                        Text(
                            if (isAdultUnlocked) "Currently Unlocked" else "Protected (Fail-Closed)",
                            color = GlobeColors.OnSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Button(
                        onClick = onOpenAdultPin,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlobeColors.SurfaceContainerHigh,
                            contentColor = GlobeColors.OnSurface,
                        ),
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("PIN")
                    }
                }
            }
        }

        // Optional Free API Keys
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Optional Free API Keys", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = tmdbKey,
                        onValueChange = { tmdbKey = it },
                        label = { Text("TMDB API Key (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = omdbKey,
                        onValueChange = { omdbKey = it },
                        label = { Text("OMDb API Key (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { viewModel.saveOptionalKeys(tmdbKey, omdbKey) },
                        colors = ButtonDefaults.buttonColors(containerColor = GlobeColors.ElectricCyan, contentColor = GlobeColors.OnPrimary),
                    ) {
                        Text("Save Keys")
                    }
                }
            }
        }

        // JSON Scraper Providers
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("JSON Scraper (providers.json)", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                    Text("${providers.size} provider(s) configured", color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = providersJson,
                        onValueChange = { providersJson = it },
                        label = { Text("Paste providers.json array") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            if (providersJson.isNotBlank()) {
                                viewModel.importProvidersJson(providersJson)
                                providersJson = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlobeColors.SurfaceContainerHigh,
                            contentColor = GlobeColors.OnSurface,
                        ),
                    ) {
                        Text("Import providers.json")
                    }
                }
            }
        }

        // App Updates (Zero-Config Automatic Self-Updater)
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("App Updates", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                    Text(
                        "Installed: v${updateViewModel.installedVersionName} (code ${updateViewModel.installedVersionCode}) • Auto-checks on startup",
                        color = GlobeColors.OnSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                updateViewModel.checkForUpdate(AppPlatform.MOBILE, silentOnError = false)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GlobeColors.ElectricCyan,
                                contentColor = GlobeColors.OnPrimary,
                            ),
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Check for Updates")
                        }
                        if (updateState is UpdateState.UpdateAvailable || updateState is UpdateState.ReadyToInstall) {
                            OutlinedButton(onClick = updateViewModel::openUpdateDialog) {
                                Text("Update Now", color = Color(0xFFF5C518))
                            }
                        }
                    }
                    when (val st = updateState) {
                        is UpdateState.Checking -> Text("Checking for updates...", color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
                        is UpdateState.UpToDate -> Text("You are up to date (v${st.currentVersionName})", color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
                        is UpdateState.UpdateAvailable -> Text("New version available: v${st.manifest.versionName}", color = Color(0xFFF5C518), fontWeight = FontWeight.Bold)
                        is UpdateState.Downloading -> {
                            LinearProgressIndicator(
                                progress = { st.progressPercent / 100f },
                                modifier = Modifier.fillMaxWidth(),
                                color = GlobeColors.ElectricCyan,
                            )
                            Text("Downloading update... ${st.progressPercent}%", color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
                        }
                        is UpdateState.ReadyToInstall -> Text("Update downloaded — tap Update Now to install.", color = Color(0xFFF5C518), style = MaterialTheme.typography.bodySmall)
                        is UpdateState.Error -> Text(st.message, color = GlobeColors.Error, style = MaterialTheme.typography.bodySmall)
                        UpdateState.Idle -> Unit
                    }
                }
            }
        }

        // About
        item {
            Card(colors = CardDefaults.cardColors(containerColor = GlobeColors.SurfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("About Globe IPTV", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
                    Text("Version 1.0.0 • Author: Gamal Farag", color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Text("Android 8.0+ • 1M-Entry FTS5 Engine • Free IMDb/TVmaze/Cinemeta", color = GlobeColors.OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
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
                Text("Update Available — v${manifest.versionName}", color = GlobeColors.OnSurface, fontWeight = FontWeight.Bold)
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
                    Text("Downloading APK... ${state.progressPercent}%", color = GlobeColors.ElectricCyan, style = MaterialTheme.typography.bodySmall)
                }
                if (state is UpdateState.ReadyToInstall) {
                    Text("Download complete! Tap Install Now to update without losing your data.", color = GlobeColors.ElectricCyan)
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
                        Text("Update Now", fontWeight = FontWeight.Bold)
                    }
                }
                is UpdateState.ReadyToInstall -> {
                    Button(
                        onClick = onInstall,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF5C518), contentColor = Color(0xFF0A0A0F)),
                    ) {
                        Text("Install Now", fontWeight = FontWeight.Black)
                    }
                }
                else -> Unit
            }
        },
        dismissButton = {
            if (!manifest.forceUpdate && state !is UpdateState.Downloading) {
                TextButton(onClick = onDismiss) {
                    Text("Later", color = GlobeColors.OnSurfaceVariant)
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
            text = if (unlocked) "Adult Section Unlocked" else if (viewModel.isPinConfigured) "Enter 4-Digit PIN" else "Create 4-Digit PIN",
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
                Text("Lock Adult Section")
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
