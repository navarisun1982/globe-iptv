package com.globeiptv.core.pairing

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

enum class CastTargetType {
    NONE,
    CHROMECAST,
    GLOBE_TV,
    DLNA,
}

data class UnifiedCastState(
    val isConnected: Boolean = false,
    val targetType: CastTargetType = CastTargetType.NONE,
    val deviceName: String = "",
    val deviceHost: String = "",
    val devicePort: Int = GlobeCastConstants.CAST_PORT,
    val googleCastDeviceId: String? = null,
    val dlnaDevice: DlnaDevice? = null,
    val title: String = "",
    val streamUrl: String = "",
    val headers: Map<String, String> = emptyMap(),
    val artworkUrl: String? = null,
    val subtitleUrl: String? = null,
    val subtitleLabel: String? = null,
    val isPlaying: Boolean = false,
    val isLive: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Int = 50,
    val isMuted: Boolean = false,
    val playbackSpeed: Float = 1f,
    val statusMessage: String? = null,
    val activeMediaRoute: String? = null,
)

@Singleton
class UnifiedCastSessionManager @Inject constructor(
    val googleCastManager: GoogleCastManager,
    val globeCastSender: GlobeCastSender,
    val dlnaCastManager: DlnaCastManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(UnifiedCastState())
    val state: StateFlow<UnifiedCastState> = _state.asStateFlow()

    val chromecastDevices: StateFlow<List<GoogleCastDevice>> = googleCastManager.devices
    val globeTvDevices: StateFlow<List<CastDevice>> = globeCastSender.devices
    val dlnaDevices: StateFlow<List<DlnaDevice>> = dlnaCastManager.devices
    val isDiscovering: StateFlow<Boolean> = dlnaCastManager.isDiscovering

    private var syncJob: Job? = null

    init {
        // Mirror DLNA playback state when DLNA is the active target
        scope.launch {
            dlnaCastManager.playbackState.collect { dlna ->
                if (_state.value.targetType == CastTargetType.DLNA && _state.value.isConnected) {
                    _state.update { cur ->
                        cur.copy(
                            isPlaying = dlna.isPlaying,
                            positionMs = dlna.positionMs,
                            durationMs = dlna.durationMs,
                            volume = dlna.volume,
                            isMuted = dlna.isMuted,
                        )
                    }
                }
            }
        }
        // Mirror Chromecast status when Chromecast is the active target
        scope.launch {
            googleCastManager.status.collect { gc ->
                if (_state.value.targetType == CastTargetType.CHROMECAST && _state.value.isConnected) {
                    if (!gc.isConnected) {
                        // Session ended remotely
                        _state.value = UnifiedCastState()
                    } else {
                        _state.update { cur ->
                            cur.copy(
                                isPlaying = gc.isPlaying,
                                positionMs = gc.positionMs,
                                durationMs = gc.durationMs,
                                volume = gc.volume,
                                isMuted = gc.isMuted,
                                statusMessage = gc.errorMessage ?: cur.statusMessage,
                            )
                        }
                    }
                }
            }
        }
        // Whenever DLNA discovers a TV host, also probe it for Globe TV App on port 8795
        scope.launch {
            dlnaCastManager.devices.collect { list ->
                list.forEach { dev ->
                    if (dev.host.isNotBlank()) {
                        globeCastSender.probeHost(dev.host)
                    }
                }
            }
        }
    }

    fun startDiscovery() {
        googleCastManager.startDiscovery()
        globeCastSender.startDiscovery()
        dlnaCastManager.startDiscovery()
        dlnaCastManager.devices.value.forEach { dev ->
            if (dev.host.isNotBlank()) {
                globeCastSender.probeHost(dev.host)
            }
        }
    }

    fun stopDiscovery() {
        googleCastManager.stopDiscovery()
        globeCastSender.stopDiscovery()
        dlnaCastManager.stopDiscovery()
    }

    fun setActiveMediaRoute(route: String?) {
        if (route.isNullOrBlank()) return
        _state.update { it.copy(activeMediaRoute = route) }
    }

    suspend fun castToChromecast(
        device: GoogleCastDevice,
        title: String,
        streamUrl: String,
        headers: Map<String, String> = emptyMap(),
        isLive: Boolean = false,
        startPositionMs: Long = 0L,
        subtitleUrl: String? = null,
        subtitleLabel: String? = null,
        artworkUrl: String? = null,
    ): Result<String> {
        stopOtherTargets(keep = CastTargetType.CHROMECAST)
        return googleCastManager.castToDevice(
            deviceId = device.id,
            title = title,
            streamUrl = streamUrl,
            headers = headers,
            isLive = isLive,
            startPositionMs = startPositionMs,
            subtitleUrl = subtitleUrl,
            subtitleLabel = subtitleLabel,
            artworkUrl = artworkUrl,
        ).onSuccess { name ->
            _state.update { prev ->
                prev.copy(
                    isConnected = true,
                    targetType = CastTargetType.CHROMECAST,
                    deviceName = name,
                    googleCastDeviceId = device.id,
                    dlnaDevice = null,
                    title = title,
                    streamUrl = streamUrl,
                    headers = headers,
                    artworkUrl = artworkUrl,
                    subtitleUrl = subtitleUrl,
                    subtitleLabel = subtitleLabel,
                    isPlaying = true,
                    isLive = isLive,
                    positionMs = startPositionMs,
                    playbackSpeed = 1f,
                    statusMessage = "✓ Casting to $name",
                )
            }
        }
    }

    suspend fun castToGlobeTv(
        host: String,
        port: Int = GlobeCastConstants.CAST_PORT,
        title: String,
        streamUrl: String,
        headers: Map<String, String> = emptyMap(),
        isLive: Boolean = false,
        startPositionMs: Long = 0L,
        subtitleUrl: String? = null,
        subtitleLabel: String? = null,
        subtitleColor: String? = null,
        subtitleSize: String? = null,
        artworkUrl: String? = null,
    ): Result<String> {
        stopOtherTargets(keep = CastTargetType.GLOBE_TV)
        val req = CastPlayRequest(
            title = title,
            streamUrl = streamUrl,
            headers = headers,
            isLive = isLive,
            positionMs = startPositionMs,
            subtitleUrl = subtitleUrl,
            subtitleLabel = subtitleLabel,
            subtitleColor = subtitleColor,
            subtitleSize = subtitleSize,
        )
        return globeCastSender.castToDevice(host, port, req).onSuccess { devName ->
            val cleanedHost = host.trim()
                .removePrefix("http://")
                .removePrefix("https://")
                .substringBefore("/")
                .substringBefore(":")
            _state.update { prev ->
                prev.copy(
                    isConnected = true,
                    targetType = CastTargetType.GLOBE_TV,
                    deviceName = devName,
                    deviceHost = cleanedHost,
                    devicePort = port,
                    googleCastDeviceId = null,
                    dlnaDevice = null,
                    title = title,
                    streamUrl = streamUrl,
                    headers = headers,
                    artworkUrl = artworkUrl,
                    subtitleUrl = subtitleUrl,
                    subtitleLabel = subtitleLabel,
                    isPlaying = true,
                    isLive = isLive,
                    positionMs = startPositionMs,
                    playbackSpeed = 1f,
                    statusMessage = "✓ Casting to $devName",
                )
            }
            startGlobeTvPolling(cleanedHost, port)
        }
    }

    suspend fun castToDlna(
        device: DlnaDevice,
        title: String,
        streamUrl: String,
        headers: Map<String, String> = emptyMap(),
        isLive: Boolean = false,
        startPositionMs: Long = 0L,
        subtitleUrl: String? = null,
        subtitleLabel: String? = null,
        artworkUrl: String? = null,
    ): Result<String> {
        stopOtherTargets(keep = CastTargetType.DLNA)
        return dlnaCastManager.castToDevice(
            device = device,
            title = title,
            streamUrl = streamUrl,
            headers = headers,
            isLive = isLive,
            startPositionMs = startPositionMs,
            subtitleUrl = subtitleUrl,
            subtitleLabel = subtitleLabel,
            artworkUrl = artworkUrl,
        ).onSuccess { devName ->
            _state.update { prev ->
                prev.copy(
                    isConnected = true,
                    targetType = CastTargetType.DLNA,
                    deviceName = devName,
                    deviceHost = device.host,
                    dlnaDevice = device,
                    googleCastDeviceId = null,
                    title = title,
                    streamUrl = streamUrl,
                    headers = headers,
                    artworkUrl = artworkUrl,
                    subtitleUrl = subtitleUrl,
                    subtitleLabel = subtitleLabel,
                    isPlaying = true,
                    isLive = isLive,
                    positionMs = startPositionMs,
                    playbackSpeed = 1f,
                    statusMessage = "✓ Casting to $devName",
                )
            }
        }
    }

    suspend fun castMediaToCurrentTarget(
        title: String,
        streamUrl: String,
        headers: Map<String, String> = emptyMap(),
        isLive: Boolean = false,
        startPositionMs: Long = 0L,
        subtitleUrl: String? = null,
        subtitleLabel: String? = null,
        subtitleColor: String? = null,
        subtitleSize: String? = null,
        artworkUrl: String? = null,
    ): Result<String> {
        val cur = _state.value
        if (!cur.isConnected) return Result.failure(IllegalStateException("Not connected to any cast device"))
        return when (cur.targetType) {
            CastTargetType.CHROMECAST -> {
                val id = cur.googleCastDeviceId ?: return Result.failure(IllegalStateException("Missing Chromecast ID"))
                castToChromecast(
                    device = GoogleCastDevice(id = id, name = cur.deviceName, description = ""),
                    title = title,
                    streamUrl = streamUrl,
                    headers = headers,
                    isLive = isLive,
                    startPositionMs = startPositionMs,
                    subtitleUrl = subtitleUrl,
                    subtitleLabel = subtitleLabel,
                    artworkUrl = artworkUrl,
                )
            }
            CastTargetType.GLOBE_TV -> {
                castToGlobeTv(
                    host = cur.deviceHost,
                    port = cur.devicePort,
                    title = title,
                    streamUrl = streamUrl,
                    headers = headers,
                    isLive = isLive,
                    startPositionMs = startPositionMs,
                    subtitleUrl = subtitleUrl,
                    subtitleLabel = subtitleLabel,
                    subtitleColor = subtitleColor,
                    subtitleSize = subtitleSize,
                    artworkUrl = artworkUrl,
                )
            }
            CastTargetType.DLNA -> {
                val dev = cur.dlnaDevice ?: return Result.failure(IllegalStateException("Missing DLNA device"))
                castToDlna(
                    device = dev,
                    title = title,
                    streamUrl = streamUrl,
                    headers = headers,
                    isLive = isLive,
                    startPositionMs = startPositionMs,
                    subtitleUrl = subtitleUrl,
                    subtitleLabel = subtitleLabel,
                    artworkUrl = artworkUrl,
                )
            }
            CastTargetType.NONE -> Result.failure(IllegalStateException("No active cast target"))
        }
    }

    private fun startGlobeTvPolling(host: String, port: Int) {
        syncJob?.cancel()
        syncJob = scope.launch {
            var missCount = 0
            var sawActive = false
            while (isActive && _state.value.isConnected && _state.value.targetType == CastTargetType.GLOBE_TV) {
                globeCastSender.getStatus(host, port).onSuccess { st ->
                    missCount = 0
                    if (st.isActive) sawActive = true
                    if (sawActive && !st.isActive) {
                        // TV user exited the player via TV remote
                        _state.value = UnifiedCastState()
                        return@launch
                    }
                    _state.update { cur ->
                        cur.copy(
                            isPlaying = st.isPlaying,
                            positionMs = st.positionMs,
                            durationMs = if (st.durationMs > 0L) st.durationMs else cur.durationMs,
                            volume = st.volume,
                            isMuted = st.isMuted,
                            playbackSpeed = st.playbackSpeed,
                        )
                    }
                }.onFailure {
                    missCount++
                    if (missCount >= 6) {
                        _state.value = UnifiedCastState()
                        return@launch
                    }
                }
                delay(1200L)
            }
        }
    }

    private suspend fun stopOtherTargets(keep: CastTargetType) {
        val prev = _state.value
        if (!prev.isConnected || prev.targetType == keep) return
        syncJob?.cancel()
        syncJob = null
        when (prev.targetType) {
            CastTargetType.CHROMECAST -> googleCastManager.stopAndDisconnect()
            CastTargetType.DLNA -> dlnaCastManager.stopCasting()
            CastTargetType.GLOBE_TV -> {
                globeCastSender.sendCommand(prev.deviceHost, prev.devicePort, CastRemoteCommand(action = "stop"))
            }
            CastTargetType.NONE -> Unit
        }
        _state.value = UnifiedCastState(activeMediaRoute = prev.activeMediaRoute)
    }

    fun togglePlayPause() {
        val cur = _state.value
        if (!cur.isConnected) return
        scope.launch {
            when (cur.targetType) {
                CastTargetType.CHROMECAST -> googleCastManager.togglePlayPause()
                CastTargetType.DLNA -> dlnaCastManager.togglePlayPause()
                CastTargetType.GLOBE_TV -> {
                    val nextPlaying = !cur.isPlaying
                    _state.update { it.copy(isPlaying = nextPlaying) }
                    globeCastSender.sendCommand(
                        cur.deviceHost,
                        cur.devicePort,
                        CastRemoteCommand(action = "toggle_play"),
                    )
                }
                CastTargetType.NONE -> Unit
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val cur = _state.value
        if (!cur.isConnected) return
        val clamped = if (cur.durationMs > 0L) positionMs.coerceIn(0L, cur.durationMs) else positionMs.coerceAtLeast(0L)
        _state.update { it.copy(positionMs = clamped) }
        scope.launch {
            when (cur.targetType) {
                CastTargetType.CHROMECAST -> googleCastManager.seekTo(clamped)
                CastTargetType.DLNA -> dlnaCastManager.seekTo(clamped)
                CastTargetType.GLOBE_TV -> {
                    globeCastSender.sendCommand(
                        cur.deviceHost,
                        cur.devicePort,
                        CastRemoteCommand(action = "seek", valueLong = clamped),
                    )
                }
                CastTargetType.NONE -> Unit
            }
        }
    }

    fun seekBy(deltaMs: Long) {
        val cur = _state.value
        if (!cur.isConnected) return
        val target = (cur.positionMs + deltaMs).coerceAtLeast(0L)
        seekTo(target)
    }

    fun adjustVolume(delta: Int) {
        val cur = _state.value
        if (!cur.isConnected) return
        scope.launch {
            when (cur.targetType) {
                CastTargetType.CHROMECAST -> googleCastManager.adjustVolume(delta)
                CastTargetType.DLNA -> dlnaCastManager.adjustVolume(delta)
                CastTargetType.GLOBE_TV -> {
                    globeCastSender.sendCommand(
                        cur.deviceHost,
                        cur.devicePort,
                        CastRemoteCommand(action = "volume_delta", valueInt = delta),
                    ).onSuccess { (vol, muted) ->
                        _state.update { it.copy(volume = vol, isMuted = muted) }
                    }
                }
                CastTargetType.NONE -> Unit
            }
        }
    }

    fun toggleMute() {
        val cur = _state.value
        if (!cur.isConnected) return
        scope.launch {
            when (cur.targetType) {
                CastTargetType.CHROMECAST -> googleCastManager.toggleMute()
                CastTargetType.DLNA -> dlnaCastManager.toggleMute()
                CastTargetType.GLOBE_TV -> {
                    globeCastSender.sendCommand(
                        cur.deviceHost,
                        cur.devicePort,
                        CastRemoteCommand(action = "mute_toggle"),
                    ).onSuccess { (vol, muted) ->
                        _state.update { it.copy(volume = vol, isMuted = muted) }
                    }
                }
                CastTargetType.NONE -> Unit
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val cur = _state.value
        if (!cur.isConnected) return
        _state.update { it.copy(playbackSpeed = speed) }
        scope.launch {
            when (cur.targetType) {
                CastTargetType.CHROMECAST -> googleCastManager.setPlaybackSpeed(speed)
                CastTargetType.GLOBE_TV -> {
                    globeCastSender.sendCommand(
                        cur.deviceHost,
                        cur.devicePort,
                        CastRemoteCommand(action = "speed", valueFloat = speed),
                    )
                }
                else -> Unit
            }
        }
    }

    fun updateSubtitleOnActiveCast(
        subtitleUrl: String?,
        subtitleLabel: String?,
        subtitleColor: String? = null,
        subtitleSize: String? = null,
    ) {
        val cur = _state.value
        if (!cur.isConnected) return
        _state.update { it.copy(subtitleUrl = subtitleUrl, subtitleLabel = subtitleLabel) }
        scope.launch {
            when (cur.targetType) {
                CastTargetType.GLOBE_TV -> {
                    globeCastSender.sendCommand(
                        cur.deviceHost,
                        cur.devicePort,
                        CastRemoteCommand(
                            action = "subtitle",
                            string1 = subtitleUrl.orEmpty(),
                            string2 = subtitleLabel.orEmpty(),
                        ),
                    )
                }
                CastTargetType.CHROMECAST, CastTargetType.DLNA -> {
                    // Reload active stream at current position with updated subtitle track
                    if (cur.streamUrl.isNotBlank()) {
                        castMediaToCurrentTarget(
                            title = cur.title,
                            streamUrl = cur.streamUrl,
                            headers = cur.headers,
                            isLive = cur.isLive,
                            startPositionMs = cur.positionMs,
                            subtitleUrl = subtitleUrl,
                            subtitleLabel = subtitleLabel,
                            subtitleColor = subtitleColor,
                            subtitleSize = subtitleSize,
                            artworkUrl = cur.artworkUrl,
                        )
                    }
                }
                CastTargetType.NONE -> Unit
            }
        }
    }

    suspend fun disconnectAndStop(): Long {
        val cur = _state.value
        val lastPos = cur.positionMs
        syncJob?.cancel()
        syncJob = null
        when (cur.targetType) {
            CastTargetType.CHROMECAST -> googleCastManager.stopAndDisconnect()
            CastTargetType.DLNA -> dlnaCastManager.stopCasting()
            CastTargetType.GLOBE_TV -> {
                globeCastSender.sendCommand(
                    cur.deviceHost,
                    cur.devicePort,
                    CastRemoteCommand(action = "stop"),
                )
            }
            CastTargetType.NONE -> Unit
        }
        _state.value = UnifiedCastState()
        return lastPos
    }
}
