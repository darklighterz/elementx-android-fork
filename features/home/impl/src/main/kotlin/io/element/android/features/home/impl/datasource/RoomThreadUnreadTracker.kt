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
import io.element.android.features.messages.api.threads.threadReadBaseline
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * Which rooms have at least one unread thread.
 *
 * The SDK's room summary carries no thread notification count: `numUnreadNotifications` only covers the main
 * timeline, so a reply inside a thread never flagged the room in the list. This follows the thread list of
 * the rooms the user can see and applies the same rule the room's own thread list uses
 * ([isUnread]): a thread is unread when its newest event is newer than its read baseline (its own receipt or
 * the stored `readTs`), and never because the room's main timeline was read.
 *
 * Only the visible rooms are watched, so this never grows with the size of the account.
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
        threadsListService.subscribeToItemUpdates()
            .onStart {
                // One page is enough to know whether any thread is unread; the service keeps it updated.
                threadsListService.paginate()
            }
            .collect { items ->
                val userId = matrixClient.sessionId
                val metadata: ThreadMetadataMap = matrixClient.getAccountData(THREAD_METADATA_EVENT_TYPE)
                    .getOrNull()
                    ?.let { ThreadMetadataStore.parse(it, roomId.value) }
                    .orEmpty()
                val hasUnread = items.any { item ->
                    val receipt = room.userReadReceiptTimestamp(item.threadId, userId).getOrNull()
                    val baseline = threadReadBaseline(receipt, metadata[item.threadId]?.readTs)
                    item.isUnread(baseline)
                }
                _roomsWithUnreadThreads.value = if (hasUnread) {
                    _roomsWithUnreadThreads.value + roomId
                } else {
                    _roomsWithUnreadThreads.value - roomId
                }
            }
    }
}
