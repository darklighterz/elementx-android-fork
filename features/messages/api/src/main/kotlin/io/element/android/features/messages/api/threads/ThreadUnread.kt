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
 * Timestamp of the newest event, preferring [resolvedTimestamp] (the true timestamp from
 * [ThreadActivityStore]) over the SDK's — which is clamped to the root event (see [ThreadActivity]).
 */
fun ThreadListItem.latestTimestamp(resolvedTimestamp: Long?): Long = resolvedTimestamp ?: latestTimestamp()

/**
 * The thread's read baseline: the newer of its own read receipt and the client-stored `readTs`.
 *
 * Never the room's main-timeline receipt — reading the room advances it to now, so using it as a fallback
 * marked a reply read at the moment the thread list was opened to look for unread ones.
 */
fun threadReadBaseline(receiptTs: Long?, storedReadTs: Long?): Long? = listOfNotNull(receiptTs, storedReadTs).maxOrNull()

/**
 * A thread is unread when it has at least one reply, its newest event is not the user's own, and that event
 * is newer than its read baseline (or it has no baseline at all, i.e. it was never opened).
 *
 * The "not own" clause matters: replying in a thread does not always send a read receipt for your own
 * message (a reply typed from another client, or before the receipt is stored), and without this the thread
 * sat there flagged unread for a message the user had just written themselves.
 */
fun ThreadListItem.isUnread(baseline: Long?, resolvedTimestamp: Long? = null): Boolean {
    if (numberOfReplies <= 0L) return false
    if (latestEvent?.isOwn == true) return false
    return baseline == null || latestTimestamp(resolvedTimestamp) > baseline
}
