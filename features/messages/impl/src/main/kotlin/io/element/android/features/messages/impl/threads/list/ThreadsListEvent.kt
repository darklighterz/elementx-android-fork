/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.list

import io.element.android.libraries.matrix.api.core.ThreadId

sealed interface ThreadsListEvent {
    data object Paginate : ThreadsListEvent

    /** Open the per-thread action sheet (rename / pin / archive). */
    data class ShowActions(val threadId: ThreadId) : ThreadsListEvent
    data object DismissActions : ThreadsListEvent

    /** Open the rename dialog for this thread, prefilled with its current title. */
    data class StartRename(val threadId: ThreadId) : ThreadsListEvent
    data class ConfirmRename(val threadId: ThreadId, val title: String) : ThreadsListEvent
    data object CancelRename : ThreadsListEvent

    data class TogglePin(val threadId: ThreadId) : ThreadsListEvent

    /** Force the thread to read as unread until it is opened again. */
    data class MarkUnread(val threadId: ThreadId) : ThreadsListEvent

    /** Mark the thread read without opening it: clears the unread mark and advances its read receipt. */
    data class MarkRead(val threadId: ThreadId) : ThreadsListEvent

    /** The user opened the thread: drop the unread mark (the thread timeline sends the receipt). */
    data class ThreadOpened(val threadId: ThreadId) : ThreadsListEvent

    /** Open or close the thread finder. Opening drains pages so the filter covers the whole list. */
    data object ToggleSearch : ThreadsListEvent
    data class SearchQueryChange(val query: String) : ThreadsListEvent
    data class ToggleArchive(val threadId: ThreadId) : ThreadsListEvent
    data object ToggleShowArchived : ThreadsListEvent
}
