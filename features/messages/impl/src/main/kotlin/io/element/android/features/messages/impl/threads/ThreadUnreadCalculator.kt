/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads

import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * A thread is unread when its newest event is newer than the user's read receipt for that thread.
 *
 * The SDK's ThreadListItem carries no unread flag, so this is computed from receipts:
 * - the thread's own read receipt (sent when the thread timeline is opened), else
 * - the room's main-timeline receipt as a fallback, so a thread that pre-dates thread receipts
 *   does not read as unread forever;
 * - no receipt at all counts as unread (the user has never read the room).
 * Receipts are never cached here: the caller recomputes on every list emission, so a new reply
 * or a fresh read receipt is picked up immediately.
 */
@Inject
class ThreadUnreadCalculator(
    private val matrixClient: MatrixClient,
    private val room: JoinedRoom,
) {
    suspend fun unreadThreadIds(items: List<ThreadListItem>): Set<ThreadId> = coroutineScope {
        val userId = matrixClient.sessionId
        val mainReceipt = room.userReadReceiptTimestamp(threadId = null, userId = userId).getOrNull()
        items.filter { it.numberOfReplies > 0L }.map { item ->
            async {
                val threadId = item.threadId
                val latestTimestamp = item.latestEvent?.timestamp ?: item.rootEvent.timestamp
                val receipt = room.userReadReceiptTimestamp(threadId, userId).getOrNull() ?: mainReceipt
                if (receipt == null || latestTimestamp > receipt) threadId else null
            }
        }.awaitAll().filterNotNull().toSet()
    }
}
