/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.updates

data class UpdatesState(
    /** sha256 (12 chars) of the installed APK, or null if it could not be read. */
    val installedSha: String?,
    val host: String,
    /** What the host last said it serves; null until Check succeeds. */
    val remote: Updater.Remote?,
    /** True when the served build differs from the installed one. Identity is the hash. */
    val isNewer: Boolean,
    val downloadedPath: String?,
    val isChecking: Boolean,
    val isDownloading: Boolean,
    val error: String?,
    val canInstall: Boolean,
    val eventSink: (UpdatesEvent) -> Unit,
) {
    val isBusy: Boolean get() = isChecking || isDownloading
}
