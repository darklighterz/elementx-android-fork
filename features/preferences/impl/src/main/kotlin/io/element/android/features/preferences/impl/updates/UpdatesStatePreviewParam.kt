/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.updates

import androidx.compose.ui.tooling.preview.PreviewParameterProvider

open class UpdatesStatePreviewParam : PreviewParameterProvider<UpdatesState> {
    override val values: Sequence<UpdatesState>
        get() = sequenceOf(
            anUpdatesState(),
        )
}

fun anUpdatesState(
    installedSha: String? = "0662dea4bc79",
    host: String = UpdatesPresenter.DEFAULT_HOST,
    remote: Updater.Remote? = null,
    isNewer: Boolean = false,
    downloadedPath: String? = null,
    isChecking: Boolean = false,
    isDownloading: Boolean = false,
    error: String? = null,
    canInstall: Boolean = false,
): UpdatesState = UpdatesState(
    installedSha = installedSha,
    host = host,
    remote = remote,
    isNewer = isNewer,
    downloadedPath = downloadedPath,
    isChecking = isChecking,
    isDownloading = isDownloading,
    error = error,
    canInstall = canInstall,
    eventSink = {},
)
