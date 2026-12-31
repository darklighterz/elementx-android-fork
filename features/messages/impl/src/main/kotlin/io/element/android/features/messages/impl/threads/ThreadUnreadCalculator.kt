/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads

import dev.zacsweers.metro.Inject
import io.element.android.features.messages.api.threads.ThreadActivityStore
import io.element.android.features.messages.api.threads.isUnread
import io.element.android.features.messages.api.threads.resolvedLatestTimestamp
import io.element.android.features.messages.api.threads.threadReadBaseline
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * A thread is unread when its newest event is newer than the user's own read baseline for that thread.
 *
 * The SDK's ThreadListItem carries no unread flag, so this is computed from receipts:
 * - the thread's own read receipt (sent when the thread timeline is opened or the thread is marked read), and
 * - the thread's stored `readTs`, the newest event this client opened the thread at (see ThreadMetadata);
 * - **the room's main-timeline receipt is not used.** Reading the room advances it to now, so a fallback to
 *   it marked every thread read at the moment the thread list was opened to look for unread ones — a reply
 *   nobody had opened never showed as unread. A thread that was never opened and has replies is unread.
 * The rule itself lives in [isUnread], shared with the room list's per-room thread flag.
 * Receipts are never cached here: the caller recomputes on every list emission, so a new reply or a fresh
 * read receipt is picked up immediately.
 */
@Inject
class ThreadUnreadCalculator(
    private val matrixClient: MatrixClient,
    private val room: JoinedRoom,
    private val threadMetadataRepository: ThreadMetadataRepository,
    private val threadActivityStore: ThreadActivityStore,
) {
    /** Advances when a thread's true last-activity timestamp is resolved, so callers recompute unread. */
    val activityVersion get() = threadActivityStore.version

    suspend fun unreadThreadIds(items: List<ThreadListItem>): Set<ThreadId> = coroutineScope {
        val userId = matrixClient.sessionId
        val metadata = threadMetadataRepository.read(room.roomId)
        items.map { item ->
            async {
                val receipt = room.userReadReceiptTimestamp(item.threadId, userId).getOrNull()
                val baseline = threadReadBaseline(receipt, metadata[item.threadId]?.readTs)
                // The SDK's latest-event timestamp is clamped to the thread root, so a reply never
                // compared newer than the read baseline. Use the resolved true timestamp when known.
                val resolved = item.resolvedLatestTimestamp(threadActivityStore)
                item.threadId.takeIf { item.isUnread(baseline, resolved) }
            }
        }.awaitAll().filterNotNull().toSet()
    }
}
