/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.messages.api.threads.THREAD_METADATA_EVENT_TYPE
import io.element.android.features.messages.api.threads.ThreadActivityStore
import io.element.android.features.messages.api.threads.ThreadMetadataMap
import io.element.android.features.messages.api.threads.ThreadMetadataStore
import io.element.android.features.messages.api.threads.isUnread
import io.element.android.features.messages.api.threads.latestTimestamp
import io.element.android.features.messages.api.threads.resolvedLatestTimestamp
import io.element.android.features.messages.api.threads.threadReadBaseline
import io.element.android.features.messages.api.threads.withReadTs
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import io.element.android.libraries.matrix.api.room.threads.ThreadListPaginationStatus
import io.element.android.libraries.matrix.api.room.threads.ThreadsListService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Which rooms have at least one unread thread.
 *
 * The SDK's room summary carries no thread notification count: `numUnreadNotifications` only covers the main
 * timeline, so a reply inside a thread never flagged the room in the list. This follows the thread list of
 * the watched rooms and flags the room when a thread is unread by the **same rule the thread list uses**:
 * newest event newer than the thread's own read baseline (its thread receipt or the stored `readTs`), no
 * baseline meaning never opened.
 *
 * Two things this deliberately does NOT do:
 * - It does not let the room's main-timeline receipt bound the flag. Reading the room must not clear a
 *   thread reply that has not been opened — a later main-timeline message moves that receipt past the
 *   reply. The main receipt is used once only, as a migration seed for threads that pre-date thread
 *   receipts (see [updateUnreadFlag]).
 * - It does not depend on the visible or filtered room list. Under the "Unread" filter a room whose only
 *   unread is a thread is not in the list at all, so watching that list meant the room could never become
 *   flagged. `RoomListDataSource` feeds it every room instead.
 *
 * Reading a thread sends the thread's own receipt and "mark as read" stores a `readTs`; **neither is a
 * thread-list item update**, so the items flow does not emit on a read. A flagged room is therefore
 * re-evaluated every [REFRESH_MS] until it clears.
 */
@Inject
@SingleIn(SessionScope::class)
class RoomThreadUnreadTracker(
    private val matrixClient: MatrixClient,
    private val threadActivityStore: ThreadActivityStore,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) {
    private val _roomsWithUnreadThreads = MutableStateFlow<Set<RoomId>>(emptySet())
    val roomsWithUnreadThreads: StateFlow<Set<RoomId>> = _roomsWithUnreadThreads

    private val jobs = mutableMapOf<RoomId, Job>()

    /** Follows [roomIds]: a room the account has left is dropped and un-flagged. */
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

    private suspend fun watchRoom(roomId: RoomId) = coroutineScope {
        val room = matrixClient.getJoinedRoom(roomId) ?: return@coroutineScope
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
                // Every page, not only the first: an unread reply in an older thread is exactly the one
                // that must not be missed, and a busy room (80+ threads) pushes older threads off page one.
                threadsListService.drainAllPages()
            },
            refreshTicks,
            threadActivityStore.version,
        ) { items, _, _ -> items }
            .collect { items ->
                // The SDK's latest-event timestamp is clamped to the thread root; resolve the true ones
                // in the background so a reply actually compares newer than the read baseline.
                launch { threadActivityStore.resolve(roomId, items) }
                updateUnreadFlag(roomId, room, items)
            }
    }

    private suspend fun ThreadsListService.drainAllPages() {
        repeat(MAX_PAGE_DRAIN) {
            val status = subscribeToPaginationUpdates().first() as? ThreadListPaginationStatus.Idle ?: return
            if (!status.hasMoreToLoad) return
            if (paginate().isFailure) return
        }
    }

    private suspend fun updateUnreadFlag(roomId: RoomId, room: JoinedRoom, items: List<ThreadListItem>) {
        val userId = matrixClient.sessionId
        val metadata: ThreadMetadataMap = matrixClient.getAccountData(THREAD_METADATA_EVENT_TYPE)
            .getOrNull()
            ?.let { ThreadMetadataStore.parse(it, roomId.value) }
            .orEmpty()
        val mainReceipt = room.userReadReceiptTimestamp(threadId = null, userId).getOrNull()

        var seeded: ThreadMetadataMap = metadata
        val hasUnread = items.any { item ->
            val receipt = room.userReadReceiptTimestamp(item.threadId, userId).getOrNull()
            val baseline = threadReadBaseline(receipt, metadata[item.threadId]?.readTs)
            // True timestamp of the newest event; null while unresolved, in which case the clamped SDK
            // value cannot make a reply look newer than the baseline (the pre-fix behaviour).
            val resolved = item.resolvedLatestTimestamp(threadActivityStore)
            val latest = item.latestTimestamp(resolved)
            val effectiveBaseline = if (baseline == null && mainReceipt != null && latest <= mainReceipt) {
                // Migration only: a thread with no thread receipt and no stored baseline that is older than
                // the user's last read of the room is taken as read ONCE and persisted as `readTs`. From then
                // on only the thread's own baseline decides, so reading the room can never hide a reply that
                // arrives afterwards. Reading the room stays non-clearing for every thread seeded this way.
                seeded = seeded.withReadTs(item.threadId, latest)
                latest
            } else {
                baseline
            }
            item.isUnread(effectiveBaseline, resolved)
        }
        if (seeded != metadata) {
            runCatching {
                val current = matrixClient.getAccountData(THREAD_METADATA_EVENT_TYPE).getOrNull()
                matrixClient.setAccountData(
                    eventType = THREAD_METADATA_EVENT_TYPE,
                    content = ThreadMetadataStore.update(current, roomId.value, seeded),
                ).getOrThrow()
            }.onFailure { Timber.w(it, "Failed to seed thread read baselines for $roomId") }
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

        /** Upper bound on the pages drained when a room starts being watched. */
        const val MAX_PAGE_DRAIN = 10
    }
}
