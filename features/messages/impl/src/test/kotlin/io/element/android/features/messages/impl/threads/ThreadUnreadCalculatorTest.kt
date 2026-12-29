/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.threads.list.aThreadListItem
import io.element.android.features.messages.impl.threads.list.aThreadListItemEvent
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ThreadUnreadCalculatorTest {
    private val unreadThread = ThreadId("\$thread-unread")
    private val readThread = ThreadId("\$thread-read")
    private val legacyThread = ThreadId("\$thread-legacy")

    @Test
    fun `a thread newer than its receipt is unread, one at or below it is read`() = runTest {
        val baseRoom = FakeBaseRoom(
            userReadReceiptTimestampResult = { threadId, _ ->
                when (threadId) {
                    unreadThread -> Result.success(100L)
                    readThread -> Result.success(500L)
                    // No receipt for this thread: the room-level receipt (100L) is the fallback.
                    legacyThread -> Result.success(null)
                    null -> Result.success(100L)
                    else -> Result.success(null)
                }
            },
        )
        val calculator = ThreadUnreadCalculator(
            matrixClient = FakeMatrixClient(),
            room = FakeJoinedRoom(baseRoom = baseRoom),
        )
        val items = listOf(
            aThreadListItem(
                threadId = unreadThread,
                latestEvent = aThreadListItemEvent(threadId = unreadThread, timestamp = 200L),
            ),
            aThreadListItem(
                threadId = readThread,
                latestEvent = aThreadListItemEvent(threadId = readThread, timestamp = 400L),
            ),
            aThreadListItem(
                threadId = legacyThread,
                latestEvent = aThreadListItemEvent(threadId = legacyThread, timestamp = 50L),
            ),
        )

        assertThat(calculator.unreadThreadIds(items)).containsExactly(unreadThread)
    }

    @Test
    fun `a thread with no receipt at all is unread`() = runTest {
        val baseRoom = FakeBaseRoom(
            userReadReceiptTimestampResult = { _, _ -> Result.success(null) },
        )
        val calculator = ThreadUnreadCalculator(
            matrixClient = FakeMatrixClient(),
            room = FakeJoinedRoom(baseRoom = baseRoom),
        )
        val items = listOf(
            aThreadListItem(threadId = unreadThread, latestEvent = aThreadListItemEvent(threadId = unreadThread, timestamp = 1L)),
        )
        assertThat(calculator.unreadThreadIds(items)).containsExactly(unreadThread)
    }

    @Test
    fun `a thread with no replies yet is never unread`() = runTest {
        val baseRoom = FakeBaseRoom(
            userReadReceiptTimestampResult = { _, _ -> Result.success(null) },
        )
        val calculator = ThreadUnreadCalculator(
            matrixClient = FakeMatrixClient(),
            room = FakeJoinedRoom(baseRoom = baseRoom),
        )
        val items = listOf(
            aThreadListItem(threadId = unreadThread, numberOfReplies = 0L),
        )
        assertThat(calculator.unreadThreadIds(items)).isEmpty()
    }
}
