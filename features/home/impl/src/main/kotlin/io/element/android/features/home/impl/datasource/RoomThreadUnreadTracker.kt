/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.messages.api.threads.THREAD_METADATA_EVENT_TYPE
import io.element.android.features.messages.api.threads.ThreadMetadataMap
import io.element.android.features.messages.api.threads.ThreadMetadataStore
import io.element.android.features.messages.api.threads.isUnread
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * Which rooms have at least one unread thread.
 *
 * The SDK's room summary carries no thread notification count: `numUnreadNotifications` only covers the main
 * timeline, so a reply inside a thread never flagged the room in the list. This follows the thread list of
 * the rooms the user can see and flags the room when a thread's newest reply is newer than every baseline
 * that could have shown it to the user:
 * - the thread's own read receipt (opening the thread),
 * - the stored `readTs` ("mark as read" from the thread list),
 * - **the room's main-timeline receipt** — each thread summary in the main timeline previews the thread's
 *   latest reply, so once the user has read the room that reply has been seen, and the room row's unread
 *   dot must clear on reading the room. (The thread list keeps its stricter rule: a thread there stays
 *   unread until the thread itself is opened.)
 *
 * Reading a thread sends the thread's own receipt and "mark as read" stores a `readTs`; **neither is a
 * thread-list item update**, so the items flow does not emit on a read. A flagged room is therefore
 * re-evaluated every [REFRESH_MS] until it clears.
 *
 * Only the visible rooms are watched, so this never grows with the size of the account, and only a room
 * that is currently flagged is polled.
 */
@Inject
@SingleIn(SessionScope::class)
class RoomThreadUnreadTracker(
    private val matrixClient: MatrixClient,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) {
    private val _roomsWithUnreadThreads = MutableStateFlow<Set<RoomId>>(emptySet())
    val roomsWithUnreadThreads: StateFlow<Set<RoomId>> = _roomsWithUnreadThreads

    private val jobs = mutableMapOf<RoomId, Job>()

    /** Follows [roomIds] only: rooms scrolled out of the list are dropped and un-flagged. */
    fun watch(roomIds: List<RoomId>) {
        val wanted = roomIds.toSet()
        jobs.keys.filterNot { it in wanted }.forEach { roomId ->
            jobs.remove(roomId)?.cancel()
            _roomsWithUnreadThreads.value = _roomsWithUnreadThreads.value - roomId
        }
        wanted.filterNot { it in jobs }.forEach { roomId ->
            jobs[roomId] = sessionCoroutineScope.launch { watchRoom(roomId) }
        }
    }

    private suspend fun watchRoom(roomId: RoomId) {
        val room = matrixClient.getJoinedRoom(roomId) ?: return
        val threadsListService = room.threadsListService
        // The item flow wakes on a new reply, but not on a receipt, so a flagged room is re-evaluated on
        // this tick as well — until reading the thread has cleared the flag.
        val refreshTicks = flow {
            emit(Unit)
            while (true) {
                delay(REFRESH_MS)
                if (roomId in _roomsWithUnreadThreads.value) emit(Unit)
            }
        }
        combine(
            threadsListService.subscribeToItemUpdates().onStart {
                // One page is enough to know whether any thread is unread; the service keeps it updated.
                threadsListService.paginate()
            },
            refreshTicks,
        ) { items, _ -> items }
            .collect { items -> updateUnreadFlag(roomId, room, items) }
    }

    private suspend fun updateUnreadFlag(roomId: RoomId, room: JoinedRoom, items: List<ThreadListItem>) {
        val userId = matrixClient.sessionId
        val metadata: ThreadMetadataMap = matrixClient.getAccountData(THREAD_METADATA_EVENT_TYPE)
            .getOrNull()
            ?.let { ThreadMetadataStore.parse(it, roomId.value) }
            .orEmpty()
        val mainReceipt = room.userReadReceiptTimestamp(threadId = null, userId).getOrNull()
        val hasUnread = items.any { item ->
            val threadMetadata = metadata[item.threadId]
            val receipt = room.userReadReceiptTimestamp(item.threadId, userId).getOrNull()
            val baseline = listOfNotNull(receipt, threadMetadata?.readTs, mainReceipt).maxOrNull()
            item.isUnread(baseline)
        }
        _roomsWithUnreadThreads.value = if (hasUnread) {
            _roomsWithUnreadThreads.value + roomId
        } else {
            _roomsWithUnreadThreads.value - roomId
        }
    }

    companion object {
        /** How often a flagged room is re-read while its unread thread has not been read yet. */
        const val REFRESH_MS = 1_000L
    }
}
