/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.list

import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import kotlinx.collections.immutable.ImmutableList

data class ThreadsListState(
    val roomId: RoomId,
    val roomName: String,
    val roomAvatarUrl: String?,
    val isRoomTombstoned: Boolean,
    val heroes: ImmutableList<AvatarData>,
    /** Active threads: pinned first, then most recently active. */
    val threads: ImmutableList<ThreadListRowItem>,
    /** Whether the thread finder field is open; rows are filtered by [searchQuery] while it is. */
    val isSearchActive: Boolean = false,
    val searchQuery: String = "",
    /** Archived threads, collapsed behind a section header unless [showArchived]. */
    val archivedThreads: ImmutableList<ThreadListRowItem>,
    val showArchived: Boolean,
    /** Thread whose action sheet is open, if any. */
    val actionsThreadId: ThreadId?,
    /** Thread whose rename dialog is open, if any. */
    val renamingThreadId: ThreadId?,
    /** Current title of [renamingThreadId], used to prefill the dialog. */
    val renamingTitle: String,
    val eventSink: (ThreadsListEvent) -> Unit,
) {
    /** True only when the room has no threads at all — a search with no matches is not an empty room. */
    val isEmpty: Boolean get() = threads.isEmpty() && archivedThreads.isEmpty() && !isSearchActive

    /** True when a search is active, has a query, and matched nothing. */
    val hasNoSearchResults: Boolean
        get() = isSearchActive && searchQuery.isNotBlank() && threads.isEmpty() && archivedThreads.isEmpty()
}
