/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.updates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.FilledTextField
import io.element.android.libraries.designsystem.theme.components.Text

@Composable
fun UpdatesView(
    state: UpdatesState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PreferencePage(
        modifier = modifier,
        onBackClick = onBackClick,
        title = stringResource(R.string.screen_updates_title),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.screen_updates_this_build, state.installedSha ?: "?"),
            )
            FilledTextField(
                value = state.host,
                onValueChange = { state.eventSink(UpdatesEvent.HostChanged(it)) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isBusy,
                label = { Text(stringResource(R.string.screen_updates_host)) },
                singleLine = true,
            )
            Button(
                text = stringResource(R.string.screen_updates_check),
                onClick = { state.eventSink(UpdatesEvent.Check) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isBusy,
                showProgress = state.isChecking,
            )
            state.remote?.let { remote ->
                Text(
                    text = if (state.isNewer) {
                        stringResource(
                            R.string.screen_updates_served,
                            remote.sha256.take(12),
                            remote.built,
                            remote.bytes / (1024 * 1024),
                        )
                    } else {
                        stringResource(R.string.screen_updates_up_to_date, remote.sha256.take(12))
                    },
                )
            }
            Button(
                text = stringResource(R.string.screen_updates_download),
                onClick = { state.eventSink(UpdatesEvent.Download) },
                modifier = Modifier.fillMaxWidth(),
                enabled = state.isNewer && state.downloadedPath == null && !state.isBusy,
                showProgress = state.isDownloading,
            )
            if (state.downloadedPath != null) {
                Text(text = stringResource(R.string.screen_updates_downloaded))
                if (!state.canInstall) {
                    Text(text = stringResource(R.string.screen_updates_allow_install))
                }
                Button(
                    text = if (state.canInstall) {
                        stringResource(R.string.screen_updates_install)
                    } else {
                        stringResource(R.string.screen_updates_open_settings)
                    },
                    onClick = {
                        state.eventSink(
                            if (state.canInstall) UpdatesEvent.Install else UpdatesEvent.OpenInstallSettings
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            state.error?.let { message ->
                Text(text = message)
            }
        }
    }
}

@PreviewsDayNight
@Composable
internal fun UpdatesViewPreview(@PreviewParameter(UpdatesStatePreviewParam::class) state: UpdatesState) = ElementPreview {
    UpdatesView(
        state = state,
        onBackClick = {},
    )
}
