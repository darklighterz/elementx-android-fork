/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.list

import io.element.android.libraries.matrix.api.room.threads.ThreadListItem

data class ThreadListRowItem(
    val item: ThreadListItem,
    val rootEventText: String?,
    val latestEventText: String?,
    val formattedTimestamp: String,
    /** Timestamp of the newest event in the thread, used for ordering the list. */
    val latestTimestamp: Long = 0L,
    /** User-given name for this thread, or null to fall back to the root message text. */
    val title: String? = null,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    /** Newest event is newer than this user's read receipt for the thread. */
    val isUnread: Boolean = false,
    /** The newest event's true timestamp is known (see ThreadActivityStore); until then the SDK's is the root's date. */
    val activityResolved: Boolean = false,
) {
    /** What the row shows as its headline. */
    val headline: String? get() = title ?: rootEventText

    /** Whether the thread finder should show this row for [query]: name, root text or last reply. */
    fun matches(query: String): Boolean {
        return headline?.contains(query, ignoreCase = true) == true ||
            rootEventText?.contains(query, ignoreCase = true) == true ||
            latestEventText?.contains(query, ignoreCase = true) == true
    }
}
