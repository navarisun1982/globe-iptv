package com.globeiptv.feature.player

import androidx.lifecycle.ViewModel
import com.globeiptv.core.player.OfflineDownloadItem
import com.globeiptv.core.player.OfflineDownloadManager
import com.globeiptv.feature.settings.AppSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloadManager: OfflineDownloadManager,
    private val settingsRepository: AppSettingsRepository,
) : ViewModel() {

    val downloads: StateFlow<List<OfflineDownloadItem>> = downloadManager.downloads

    fun startDownload(
        title: String,
        streamUrl: String,
        headers: Map<String, String> = emptyMap(),
        posterUrl: String? = null,
    ): String {
        if (!settingsRepository.settings.value.canUseDownloads) {
            return "Offline Downloads require Ultra plan"
        }
        return downloadManager.startDownload(
            title = title,
            streamUrl = streamUrl,
            headers = headers,
            posterUrl = posterUrl,
        )
    }

    fun deleteDownload(id: String) = downloadManager.deleteDownload(id)
}
