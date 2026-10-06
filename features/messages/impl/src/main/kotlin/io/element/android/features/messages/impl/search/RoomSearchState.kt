/*
 * Copyright (c) 2026 Element Creations Ltd.
 * Copyright 2026 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.search

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Immutable
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.api.core.EventId
import kotlinx.collections.immutable.ImmutableList

@Immutable
data class RoomSearchState(
    val queryState: TextFieldState,
    val results: AsyncData<ImmutableList<RoomSearchResultItem>>,
    val eventSink: (RoomSearchEvent) -> Unit,
)

/** One message matching the query, ready to render. */
@Immutable
data class RoomSearchResultItem(
    val eventId: EventId,
    val body: String,
    val formattedTimestamp: String,
)
