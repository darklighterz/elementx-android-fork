/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.api.threads.ThreadMetadata
import io.element.android.features.messages.api.threads.ThreadMetadataMap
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
    private val neverOpenedThread = ThreadId("\$thread-never-opened")

    @Test
    fun `a thread newer than its own receipt is unread, one at or below it is read`() = runTest {
        val baseRoom = FakeBaseRoom(
            userReadReceiptTimestampResult = { threadId, _ ->
                when (threadId) {
                    unreadThread -> Result.success(100L)
                    readThread -> Result.success(500L)
                    // Never opened in this client: no thread-scoped receipt.
                    neverOpenedThread -> Result.success(null)
                    null -> Result.success(100L)
                    else -> Result.success(null)
                }
            },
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
                threadId = neverOpenedThread,
                latestEvent = aThreadListItemEvent(threadId = neverOpenedThread, timestamp = 50L),
            ),
        )

        assertThat(aCalculator(baseRoom).unreadThreadIds(items)).containsExactly(unreadThread, neverOpenedThread)
    }

    @Test
    fun `reading the room does not mark a thread read - only the thread's own baseline does`() = runTest {
        // The room's main-timeline receipt is newer than the reply. The old fallback used it as the
        // thread's receipt, so opening the room to look for an unread thread cleared the reply before it
        // was ever seen.
        val baseRoom = FakeBaseRoom(
            userReadReceiptTimestampResult = { threadId, _ ->
                when (threadId) {
                    null -> Result.success(900L)
                    else -> Result.success(null)
                }
            },
        )
        val items = listOf(
            aThreadListItem(
                threadId = neverOpenedThread,
                latestEvent = aThreadListItemEvent(threadId = neverOpenedThread, timestamp = 200L),
            ),
        )

        assertThat(aCalculator(baseRoom).unreadThreadIds(items)).containsExactly(neverOpenedThread)
    }

    @Test
    fun `the stored read timestamp is a baseline when there is no thread receipt`() = runTest {
        val baseRoom = FakeBaseRoom(userReadReceiptTimestampResult = { _, _ -> Result.success(null) })
        val metadata: ThreadMetadataMap = mapOf(
            // Opened at the newest event: read.
            readThread to ThreadMetadata(readTs = 300L),
            // Opened before the newest event: the reply after it is unread.
            neverOpenedThread to ThreadMetadata(readTs = 100L),
        )
        val items = listOf(
            aThreadListItem(
                threadId = readThread,
                latestEvent = aThreadListItemEvent(threadId = readThread, timestamp = 200L),
            ),
            aThreadListItem(
                threadId = neverOpenedThread,
                latestEvent = aThreadListItemEvent(threadId = neverOpenedThread, timestamp = 200L),
            ),
        )

        assertThat(aCalculator(baseRoom, metadata).unreadThreadIds(items)).containsExactly(neverOpenedThread)
    }

    @Test
    fun `the newer of the receipt and the stored read timestamp decides`() = runTest {
        val baseRoom = FakeBaseRoom(
            userReadReceiptTimestampResult = { threadId, _ ->
                when (threadId) {
                    unreadThread -> Result.success(100L)
                    readThread -> Result.success(500L)
                    else -> Result.success(null)
                }
            },
        )
        // unreadThread: receipt 100 is newer than the stored 50, latest 200 -> unread.
        // readThread: the receipt (500) is newer than the stored 100, latest 400 -> read.
        val metadata: ThreadMetadataMap = mapOf(
            unreadThread to ThreadMetadata(readTs = 50L),
            readThread to ThreadMetadata(readTs = 100L),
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
        )

        assertThat(aCalculator(baseRoom, metadata).unreadThreadIds(items)).containsExactly(unreadThread)
    }

    @Test
    fun `a thread with no receipt and no stored baseline is unread`() = runTest {
        val baseRoom = FakeBaseRoom(
            userReadReceiptTimestampResult = { _, _ -> Result.success(null) },
        )
        val items = listOf(
            aThreadListItem(threadId = unreadThread, latestEvent = aThreadListItemEvent(threadId = unreadThread, timestamp = 1L)),
        )
        assertThat(aCalculator(baseRoom).unreadThreadIds(items)).containsExactly(unreadThread)
    }

    @Test
    fun `a thread with no replies yet is never unread`() = runTest {
        val baseRoom = FakeBaseRoom(
            userReadReceiptTimestampResult = { _, _ -> Result.success(null) },
        )
        val items = listOf(
            aThreadListItem(threadId = unreadThread, numberOfReplies = 0L),
        )
        assertThat(aCalculator(baseRoom).unreadThreadIds(items)).isEmpty()
    }

    @Test
    fun `a thread whose newest message is my own is not unread`() = runTest {
        val baseRoom = FakeBaseRoom(userReadReceiptTimestampResult = { _, _ -> Result.success(null) })
        val items = listOf(
            aThreadListItem(
                threadId = unreadThread,
                latestEvent = aThreadListItemEvent(threadId = unreadThread, timestamp = 200L, isOwn = true),
            ),
        )

        assertThat(aCalculator(baseRoom).unreadThreadIds(items)).isEmpty()
    }

    @Test
    fun `a clamped latest-event timestamp reads as unread once the true timestamp is resolved`() = runTest {
        // The SDK reports the latest event's timestamp clamped to the thread root's timestamp.
        val items = listOf(
            aThreadListItem(
                threadId = unreadThread,
                rootEvent = aThreadListItemEvent(threadId = unreadThread, timestamp = 100L),
                latestEvent = aThreadListItemEvent(threadId = ThreadId("\$reply"), timestamp = 100L),
            ),
        )
        val baseRoom = FakeBaseRoom(userReadReceiptTimestampResult = { _, _ -> Result.success(200L) })

        // Clamped timestamp (100) is older than the receipt (200): the reply looks read.
        assertThat(aCalculator(baseRoom).unreadThreadIds(items)).isEmpty()

        // Resolved true timestamp (300) is newer than the receipt: the reply is unread.
        val store = FakeThreadActivityStore().apply { timestamps[unreadThread.value] = 300L }
        assertThat(aCalculator(baseRoom, activityStore = store).unreadThreadIds(items)).containsExactly(unreadThread)
    }

    private fun aCalculator(
        baseRoom: FakeBaseRoom,
        metadata: ThreadMetadataMap = emptyMap(),
        activityStore: FakeThreadActivityStore = FakeThreadActivityStore(),
    ) = ThreadUnreadCalculator(
        matrixClient = FakeMatrixClient(),
        room = FakeJoinedRoom(baseRoom = baseRoom),
        threadMetadataRepository = FakeThreadMetadataRepository(metadata),
        threadActivityStore = activityStore,
    )
}
