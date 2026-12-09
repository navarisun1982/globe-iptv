package com.globeiptv.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.globeiptv.core.updater.AppPlatform
import com.globeiptv.core.updater.AppUpdateManager
import com.globeiptv.core.updater.UpdateState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val updateManager: AppUpdateManager,
    private val settingsRepository: AppSettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _showDialog = MutableStateFlow(false)
    val showDialog: StateFlow<Boolean> = _showDialog.asStateFlow()

    val installedVersionName: String
        get() = updateManager.getInstalledVersionName()

    val installedVersionCode: Int
        get() = updateManager.getInstalledVersionCode()

    fun checkForUpdate(platform: AppPlatform, silentOnError: Boolean = false) {
        viewModelScope.launch {
            if (!silentOnError) {
                _state.value = UpdateState.Checking
            }
            val result = updateManager.checkForUpdate(platform = platform)
            if (silentOnError && result is UpdateState.Error) {
                // Keep quiet on background startup checks if offline or repo not published yet
                return@launch
            }
            _state.value = result
            if (result is UpdateState.UpdateAvailable) {
                _showDialog.value = true
            }
        }
    }

    fun forceReinstallLatest(platform: AppPlatform) {
        viewModelScope.launch {
            _state.value = UpdateState.Checking
            val result = updateManager.checkForUpdate(
                platform = platform,
                allowSameVersionReinstall = true,
            )
            _state.value = result
            if (result is UpdateState.UpdateAvailable) {
                startDownload()
            }
        }
    }

    fun openUpdateDialog() {
        _showDialog.value = true
    }

    fun dismissDialog() {
        val current = _state.value
        val force = (current as? UpdateState.UpdateAvailable)?.manifest?.forceUpdate == true
        if (!force) {
            _showDialog.value = false
        }
    }

    fun startDownload() {
        val current = _state.value as? UpdateState.UpdateAvailable ?: return
        viewModelScope.launch {
            updateManager.downloadUpdate(
                manifest = current.manifest,
                apkUrl = current.apkUrl,
                expectedSha256 = current.expectedSha256,
            ).collect { progressState ->
                _state.value = progressState
                if (progressState is UpdateState.ReadyToInstall) {
                    updateManager.launchInstaller(progressState.apkFile)
                }
            }
        }
    }

    fun installDownloadedApk() {
        val current = _state.value as? UpdateState.ReadyToInstall ?: return
        updateManager.launchInstaller(current.apkFile)
    }
}
