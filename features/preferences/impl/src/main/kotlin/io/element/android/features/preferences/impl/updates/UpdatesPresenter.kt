/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.updates

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import kotlinx.coroutines.launch
import java.io.File

@Inject
class UpdatesPresenter(
    private val updater: AppUpdater,
) : Presenter<UpdatesState> {

    companion object {
        /**
         * The fork's main branch manifest on GitHub: each published build commits the APK's sha256
         * there (and the APK is a GitHub release asset), so the phone checks the internet rather
         * than a LAN host. A LAN host:port can still be typed in the screen.
         */
        const val DEFAULT_HOST = "https://raw.githubusercontent.com/darklighterz/elementx-android-fork/main/manifest.json"
    }

    @Composable
    override fun present(): UpdatesState {
        val coroutineScope = rememberCoroutineScope()
        var host by remember { mutableStateOf(DEFAULT_HOST) }
        var installedSha by remember { mutableStateOf<String?>(null) }
        var remote by remember { mutableStateOf<Updater.Remote?>(null) }
        var downloadedPath by remember { mutableStateOf<String?>(null) }
        var isChecking by remember { mutableStateOf(false) }
        var isDownloading by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        var canInstall by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            installedSha = updater.installed()?.sha256
            canInstall = updater.canInstall()
        }

        // Android revokes "install unknown apps" when an app goes unused, so the answer must be
        // re-read on every resume and when the user comes back from the settings screen.
        LifecycleResumeEffect(Unit) {
            canInstall = updater.canInstall()
            onPauseOrDispose { }
        }

        fun handleEvent(event: UpdatesEvent) {
            when (event) {
                is UpdatesEvent.HostChanged -> {
                    host = event.host
                    remote = null
                    downloadedPath = null
                    error = null
                }
                UpdatesEvent.Check -> coroutineScope.launch {
                    isChecking = true
                    error = null
                    downloadedPath = null
                    runCatching { updater.check(host) }
                        .onSuccess {
                            installedSha = updater.installed()?.sha256
                            remote = it
                        }
                        .onFailure {
                            remote = null
                            error = it.message ?: it.toString()
                        }
                    isChecking = false
                }
                UpdatesEvent.Download -> {
                    val checked = remote ?: return
                    coroutineScope.launch {
                        isDownloading = true
                        error = null
                        runCatching { updater.download(host, checked) }
                            .onSuccess { downloadedPath = it.absolutePath }
                            .onFailure { error = it.message ?: it.toString() }
                        isDownloading = false
                    }
                }
                UpdatesEvent.Install -> {
                    val path = downloadedPath ?: return
                    // Re-read rather than trust the cached value: the user may have just returned
                    // from the settings screen where they granted it.
                    canInstall = updater.canInstall()
                    if (canInstall) {
                        updater.install(File(path))
                    } else {
                        updater.openInstallSettings()
                    }
                }
                UpdatesEvent.OpenInstallSettings -> updater.openInstallSettings()
                UpdatesEvent.RefreshPermission -> canInstall = updater.canInstall()
            }
        }

        return UpdatesState(
            installedSha = installedSha?.take(12),
            host = host,
            remote = remote,
            isNewer = remote != null && installedSha != null && remote?.sha256 != installedSha,
            downloadedPath = downloadedPath,
            isChecking = isChecking,
            isDownloading = isDownloading,
            error = error,
            canInstall = canInstall,
            eventSink = ::handleEvent,
        )
    }
}
