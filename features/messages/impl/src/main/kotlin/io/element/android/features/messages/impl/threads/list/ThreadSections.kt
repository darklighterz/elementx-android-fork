/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.list

/**
 * Splits rows into the sections the list shows: pinned first, then the rest, then archived. **Every
 * section is ordered by the date of the thread's last message, newest first** — so the sort key is the
 * same everywhere; pinning only decides which section a thread is in, and an archived thread always sits
 * in the archived section even if it is also pinned.
 */
internal fun List<ThreadListRowItem>.splitForDisplay(): ThreadSections {
    val byLastMessage = compareByDescending<ThreadListRowItem> { it.latestTimestamp }
    val (archived, live) = partition { it.isArchived }
    val (pinned, rest) = live.partition { it.isPinned }
    return ThreadSections(
        pinned = pinned.sortedWith(byLastMessage),
        active = rest.sortedWith(byLastMessage),
        archived = archived.sortedWith(byLastMessage),
    )
}

internal data class ThreadSections(
    val pinned: List<ThreadListRowItem> = emptyList(),
    val active: List<ThreadListRowItem>,
    val archived: List<ThreadListRowItem>,
)
