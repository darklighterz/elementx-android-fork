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
    fun `reading the room's main timeline clears a thread's flag, because the thread summary previews the reply`() = runTest {
        var roomReceipt: Long? = null
        val threadsListService = FakeThreadsListService()
        val tracker = aTracker(threadsListService, roomReceipt = { roomReceipt })
        tracker.watch(listOf(A_ROOM_ID))

        threadsListService.emit(listOf(aThreadItem(rootId = "\$thread-root", latestTs = 200L)))
        runCurrent()
        assertThat(tracker.roomsWithUnreadThreads.value).containsExactly(A_ROOM_ID)

        // The user read the room (not the thread): the main-timeline receipt passes the reply, so the room
        // must not stay flagged unread for a reply the summary already showed.
        roomReceipt = 300L
        advanceTimeBy(RoomThreadUnreadTracker.REFRESH_MS + 1)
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
    ): RoomThreadUnreadTracker {
        val baseRoom = FakeBaseRoom(
            userReadReceiptTimestampResult = { threadId, _ ->
                Result.success(if (threadId == null) roomReceipt() else threadReceipt())
            },
        )
        val joinedRoom = FakeJoinedRoom(baseRoom = baseRoom, threadsListService = threadsListService)
        val matrixClient = FakeMatrixClient(
            getAccountDataLambda = { Result.success(metadataJson) },
        ).apply {
            givenGetRoomResult(A_ROOM_ID, joinedRoom)
        }
        return RoomThreadUnreadTracker(matrixClient, backgroundScope)
    }

    private fun aThreadItem(rootId: String, latestTs: Long): ThreadListItem {
        val event = ThreadListItemEvent(
            eventId = EventId(rootId),
            senderId = UserId("@a-user-id:server"),
            senderProfile = ProfileDetails.Unavailable,
            isOwn = false,
            content = null,
            timestamp = latestTs,
        )
        return ThreadListItem(
            rootEvent = event,
            latestEvent = event,
            numberOfReplies = 1,
        )
    }
}
