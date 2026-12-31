/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package io.element.android.features.home.impl.datasource

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import io.element.android.libraries.matrix.api.room.threads.ThreadListItemEvent
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.threads.FakeThreadsListService
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RoomThreadUnreadTrackerTest {
    @Test
    fun `a room flagged for a thread reply clears once the thread's own receipt moves past the reply`() = runTest {
        var threadReceipt: Long? = null
        val threadsListService = FakeThreadsListService()
        val tracker = aTracker(threadsListService, threadReceipt = { threadReceipt })
        tracker.watch(listOf(A_ROOM_ID))

        // A reply inside an unopened thread arrives: no receipt -> the room is flagged unread.
        threadsListService.emit(listOf(aThreadItem(rootId = "\$thread-root", latestTs = 200L)))
        runCurrent()
        assertThat(tracker.roomsWithUnreadThreads.value).containsExactly(A_ROOM_ID)

        // Reading the thread sends the thread's receipt, which is NOT a thread-list item update. Without
        // the re-read the flag never cleared and the room stayed unread until some other thread moved.
        threadReceipt = 300L
        advanceTimeBy(RoomThreadUnreadTracker.REFRESH_MS + 1)
        runCurrent()
        assertThat(tracker.roomsWithUnreadThreads.value).isEmpty()

        // A newer reply is a thread-list item update and flags the room again.
        threadsListService.emit(listOf(aThreadItem(rootId = "\$thread-root", latestTs = 400L)))
        runCurrent()
        assertThat(tracker.roomsWithUnreadThreads.value).containsExactly(A_ROOM_ID)
    }

    @Test
    fun `an old thread with no receipt is seeded read once, and a new reply to it flags the room again`() = runTest {
        var roomReceipt: Long? = 300L
        var threadReceipt: Long? = null
        val saved = mutableListOf<String>()
        val threadsListService = FakeThreadsListService()
        val tracker = aTracker(
            threadsListService,
            roomReceipt = { roomReceipt },
            threadReceipt = { threadReceipt },
            onSetAccountData = { saved += it },
        )
        tracker.watch(listOf(A_ROOM_ID))

        // Migration: thread with no thread receipt whose newest event predates the user's last room read.
        threadsListService.emit(listOf(aThreadItem(rootId = "\$thread-root", latestTs = 200L)))
        runCurrent()
        assertThat(tracker.roomsWithUnreadThreads.value).isEmpty()
        assertThat(saved).hasSize(1)
        assertThat(saved.single()).contains("\"readTs\":200")

        // A reply arrives after that seed, and the user reads the room (not the thread): the room receipt
        // moving past the reply must NOT clear the flag — reading the room is not reading the thread.
        roomReceipt = 500L
        threadsListService.emit(listOf(aThreadItem(rootId = "\$thread-root", latestTs = 400L)))
        runCurrent()
        assertThat(tracker.roomsWithUnreadThreads.value).containsExactly(A_ROOM_ID)
        advanceTimeBy(RoomThreadUnreadTracker.REFRESH_MS + 1)
        runCurrent()
        assertThat(tracker.roomsWithUnreadThreads.value).containsExactly(A_ROOM_ID)

        // Opening the thread sends its own receipt, which clears the flag on the next tick.
        threadReceipt = 450L
        advanceTimeBy(RoomThreadUnreadTracker.REFRESH_MS + 1)
        runCurrent()
        assertThat(tracker.roomsWithUnreadThreads.value).isEmpty()
    }

    @Test
    fun `a clamped reply flags the room once its true timestamp is resolved`() = runTest {
        val threadId = "\$thread-root"
        // The SDK clamps the latest event's timestamp to the root's (100), older than the receipt (300):
        // by that alone the reply looks read. The resolved timestamp (500) is newer: unread.
        val store = FakeThreadActivityStore().apply { timestamps[threadId] = 500L }
        val threadsListService = FakeThreadsListService()
        val tracker = aTracker(threadsListService, threadReceipt = { 300L }, activityStore = store)
        tracker.watch(listOf(A_ROOM_ID))

        threadsListService.emit(
            listOf(
                aThreadItem(rootId = threadId, latestTs = 100L, rootTs = 100L, latestEventId = "\$reply"),
            )
        )
        runCurrent()
        assertThat(tracker.roomsWithUnreadThreads.value).containsExactly(A_ROOM_ID)
    }

    @Test
    fun `a thread with my own newest message does not flag the room`() = runTest {
        val threadsListService = FakeThreadsListService()
        val tracker = aTracker(threadsListService)
        tracker.watch(listOf(A_ROOM_ID))

        threadsListService.emit(listOf(aThreadItem(rootId = "\$thread-root", latestTs = 200L, isOwn = true)))
        runCurrent()
        assertThat(tracker.roomsWithUnreadThreads.value).isEmpty()
    }

    @Test
    fun `a room with only read threads is not flagged`() = runTest {
        val threadsListService = FakeThreadsListService()
        val tracker = aTracker(threadsListService, roomReceipt = { 300L }, threadReceipt = { 300L })
        tracker.watch(listOf(A_ROOM_ID))

        threadsListService.emit(listOf(aThreadItem(rootId = "\$thread-root", latestTs = 200L)))
        runCurrent()
        assertThat(tracker.roomsWithUnreadThreads.value).isEmpty()
    }

    private fun TestScope.aTracker(
        threadsListService: FakeThreadsListService,
        roomReceipt: () -> Long? = { null },
        threadReceipt: () -> Long? = { null },
        metadataJson: String? = null,
        onSetAccountData: (String) -> Unit = {},
        activityStore: FakeThreadActivityStore = FakeThreadActivityStore(),
    ): RoomThreadUnreadTracker {
        val baseRoom = FakeBaseRoom(
            userReadReceiptTimestampResult = { threadId, _ ->
                Result.success(if (threadId == null) roomReceipt() else threadReceipt())
            },
        )
        val joinedRoom = FakeJoinedRoom(baseRoom = baseRoom, threadsListService = threadsListService)
        // Model the account-data round trip: what the tracker seeds must be what it reads back next time.
        var storedAccountData = metadataJson
        val matrixClient = FakeMatrixClient(
            getAccountDataLambda = { Result.success(storedAccountData) },
            setAccountDataLambda = { _, content ->
                storedAccountData = content
                onSetAccountData(content)
                Result.success(Unit)
            },
        ).apply {
            givenGetRoomResult(A_ROOM_ID, joinedRoom)
        }
        return RoomThreadUnreadTracker(matrixClient, activityStore, backgroundScope)
    }

    private fun aThreadItem(
        rootId: String,
        latestTs: Long,
        isOwn: Boolean = false,
        rootTs: Long = latestTs,
        latestEventId: String = rootId,
    ): ThreadListItem {
        val event = ThreadListItemEvent(
            eventId = EventId(rootId),
            senderId = UserId(if (isOwn) "@me:server" else "@a-user-id:server"),
            senderProfile = ProfileDetails.Unavailable,
            isOwn = isOwn,
            content = null,
            timestamp = rootTs,
        )
        return ThreadListItem(
            rootEvent = event,
            latestEvent = event.copy(eventId = EventId(latestEventId), timestamp = latestTs),
            numberOfReplies = 1,
        )
    }
}
