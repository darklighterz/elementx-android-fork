/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.api.threads

import io.element.android.libraries.matrix.api.room.threads.ThreadListItem

/** Timestamp of the newest event in the thread (the latest reply, else the root). */
fun ThreadListItem.latestTimestamp(): Long = latestEvent?.timestamp ?: rootEvent.timestamp

/**
 * The thread's read baseline: the newer of its own read receipt and the client-stored `readTs`.
 *
 * Never the room's main-timeline receipt — reading the room advances it to now, so using it as a fallback
 * marked a reply read at the moment the thread list was opened to look for unread ones.
 */
fun threadReadBaseline(receiptTs: Long?, storedReadTs: Long?): Long? = listOfNotNull(receiptTs, storedReadTs).maxOrNull()

/**
 * A thread is unread when it has at least one reply and its newest event is newer than its read baseline
 * (or it has no baseline at all, i.e. it was never opened).
 */
fun ThreadListItem.isUnread(baseline: Long?): Boolean {
    if (numberOfReplies <= 0L) return false
    return baseline == null || latestTimestamp() > baseline
}
