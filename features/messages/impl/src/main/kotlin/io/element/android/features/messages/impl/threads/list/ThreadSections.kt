/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.list

/**
 * Splits rows into the two sections the list shows and orders each one **by the date of the thread's last
 * message**, newest first. Pinning marks a thread (pin icon) but does not lift it above a more recent one:
 * the list answers "what was worked on last", and a pin that reordered it would make the date column lie.
 */
internal fun List<ThreadListRowItem>.splitForDisplay(): ThreadSections {
    val byLastMessage = compareByDescending<ThreadListRowItem> { it.latestTimestamp }
    return ThreadSections(
        active = filterNot { it.isArchived }.sortedWith(byLastMessage),
        archived = filter { it.isArchived }.sortedWith(byLastMessage),
    )
}

internal data class ThreadSections(
    val active: List<ThreadListRowItem>,
    val archived: List<ThreadListRowItem>,
)
