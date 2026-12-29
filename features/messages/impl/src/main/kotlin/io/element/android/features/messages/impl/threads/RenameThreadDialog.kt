/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.components.dialogs.TextFieldDialog

/** Shared by the thread list and the thread screen so a name is set the same way from both. */
@Composable
fun ThreadRenameDialog(
    currentTitle: String?,
    onSubmit: (String) -> Unit,
    onDismissRequest: () -> Unit,
) {
    TextFieldDialog(
        title = stringResource(R.string.screen_threads_list_rename_title),
        value = currentTitle.orEmpty(),
        placeholder = stringResource(R.string.screen_threads_list_rename_placeholder),
        onSubmit = onSubmit,
        onDismissRequest = onDismissRequest,
    )
}
