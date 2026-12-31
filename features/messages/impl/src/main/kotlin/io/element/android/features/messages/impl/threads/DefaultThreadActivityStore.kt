/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.messages.api.threads.THREAD_ACTIVITY_EVENT_TYPE
import io.element.android.features.messages.api.threads.ThreadActivity
import io.element.android.features.messages.api.threads.ThreadActivityCodec
import io.element.android.features.messages.api.threads.ThreadActivityStore
import io.element.android.features.messages.api.threads.needsActivityResolution
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * Resolves the true timestamp of each thread's newest event and caches it in account data.
 *
 * The SDK's thread list item gives the newest event's id and content but a timestamp clamped to the
 * thread root (see [ThreadActivity]), so every consumer asks this store instead of trusting the item.
 * Resolution only happens for items whose newest event is not the root, is done in bounded batches
 * (one [resolve] call resolves at most [MAX_RESOLVE_BATCH] threads and returns while more remain), and
 * an already-resolved (thread, event id) pair is never looked up again. A thread that was resolved once
 * stays resolved across restarts because the answers live in [THREAD_ACTIVITY_EVENT_TYPE].
 */
@Inject
@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultThreadActivityStore(
    private val matrixClient: MatrixClient,
) : ThreadActivityStore {
    private val _version = MutableStateFlow(0L)
    override val version: StateFlow<Long> = _version

    private val mutex = Mutex()
    @Volatile
    private var index: Map<String, ThreadActivity> = emptyMap()
    private var loaded = false
    private val inFlight = mutableSetOf<String>()

    override fun timestampFor(threadId: ThreadId, latestEventId: EventId): Long? {
        val entry = index[threadId.value] ?: return null
        return entry.timestamp.takeIf { entry.eventId == latestEventId.value }
    }

    override suspend fun resolve(roomId: RoomId, items: List<ThreadListItem>) {
        ensureLoaded()
        val targets = items.mapNotNull { item ->
            val latest = item.latestEvent ?: return@mapNotNull null
            if (!item.needsActivityResolution()) return@mapNotNull null
            val cached = index[item.threadId.value]
            if (cached?.eventId == latest.eventId.value) return@mapNotNull null
            item.threadId to latest.eventId
        }
        if (targets.isEmpty()) return
        val batch = synchronized(inFlight) {
            targets.filter { it.first.value !in inFlight }
                .onEach { inFlight += it.first.value }
                .take(MAX_RESOLVE_BATCH)
        }
        if (batch.isEmpty()) return
        try {
            val room = matrixClient.getJoinedRoom(roomId) ?: return
            val resolved = mutableMapOf<String, ThreadActivity>()
            batch.forEach { (threadId, eventId) ->
                val ts = room.loadOrFetchEventTimestamp(eventId).getOrNull() ?: return@forEach
                resolved[threadId.value] = ThreadActivity(eventId = eventId.value, timestamp = ts)
            }
            if (resolved.isNotEmpty()) {
                mutex.withLock {
                    index = index + resolved
                    runCatching {
                        val current = matrixClient.getAccountData(THREAD_ACTIVITY_EVENT_TYPE).getOrNull()
                        matrixClient.setAccountData(
                            eventType = THREAD_ACTIVITY_EVENT_TYPE,
                            content = ThreadActivityCodec.update(current, roomId.value, resolved),
                        ).getOrThrow()
                    }.onFailure { Timber.w(it, "Failed to persist thread activity timestamps") }
                }
                _version.value = _version.value + 1
            }
        } finally {
            synchronized(inFlight) {
                batch.forEach { inFlight -= it.first.value }
            }
        }
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return@withLock
            val json = matrixClient.getAccountData(THREAD_ACTIVITY_EVENT_TYPE).getOrNull()
            index = ThreadActivityCodec.parse(json).values.fold(emptyMap()) { acc, threads -> acc + threads }
            loaded = true
        }
    }

    companion object {
        /** How many unresolved newest events one [resolve] call looks up. */
        const val MAX_RESOLVE_BATCH = 8
    }
}
