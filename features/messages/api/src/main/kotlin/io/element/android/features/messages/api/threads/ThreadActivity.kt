/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.api.threads

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * The true timestamp of a thread's newest event, keyed by that event's id.
 *
 * The Rust SDK clamps a thread list item's `latestEvent.timestamp` to the thread ROOT's timestamp:
 * `TimelineEvent::thread_summary_with_latest_event` builds the bundled latest reply with the root's
 * own timestamp as its max, and timestamp extraction caps at that max. So the item's latest event id
 * and content are fresh while its timestamp is the root's date — the list then dates every thread by
 * when it started and sorts by that. Resolving the newest event itself (`loadOrFetchEvent`) returns
 * its real timestamp; this store caches that per (thread, event id).
 */
data class ThreadActivity(val eventId: String, val timestamp: Long)

typealias ThreadActivityMap = Map<String, Map<String, ThreadActivity>>

/** Account data event type holding the resolved last-activity timestamp of every thread. */
const val THREAD_ACTIVITY_EVENT_TYPE = "io.element.android.dan.thread.activity"

/**
 * Session-wide cache of resolved thread last-activity timestamps.
 *
 * The SDK's thread item cannot be trusted for the timestamp (see [ThreadActivity]), so every place that
 * dates, orders or computes unread for threads asks this store, and the store resolves the newest
 * event lazily (local event cache hit, or one `loadOrFetchEvent` request) and persists the answers in
 * account data so a later open costs nothing.
 */
interface ThreadActivityStore {
    /** Advances whenever a resolved timestamp is added, so callers can rebuild rows and unread state. */
    val version: StateFlow<Long>

    /** Resolved true timestamp of [latestEventId], or null while it has not been resolved yet. */
    fun timestampFor(threadId: ThreadId, latestEventId: EventId): Long?

    /** Resolves a bounded batch of items whose newest event is not resolved yet; a no-op when done. */
    suspend fun resolve(roomId: RoomId, items: List<ThreadListItem>)
}

/**
 * True timestamp of a thread's newest event, or null when it still needs resolving.
 *
 * A thread with no reply (or whose newest event is its root) is trivially the root's timestamp: the
 * clamp cannot make that wrong. Only a thread whose newest event is a different event needs the store.
 */
fun ThreadListItem.resolvedLatestTimestamp(store: ThreadActivityStore): Long? {
    val latest = latestEvent ?: return rootEvent.timestamp
    store.timestampFor(threadId, latest.eventId)?.let { return it }
    // No stored answer: only a thread whose newest event is its own root has a trustworthy timestamp
    // (the clamp cannot hurt it); a real reply is still unresolved and returns null.
    return if (needsActivityResolution()) null else latest.timestamp
}

/** Whether the newest event's timestamp has to be resolved through the store. */
fun ThreadListItem.needsActivityResolution(): Boolean {
    val latest = latestEvent ?: return false
    return latest.eventId != rootEvent.eventId
}

/** JSON codec for [THREAD_ACTIVITY_EVENT_TYPE], total on corrupt input and capped so it cannot grow forever. */
object ThreadActivityCodec {
    private const val KEY_ROOMS = "rooms"
    private const val KEY_EVENT_ID = "eventId"
    private const val KEY_TS = "ts"

    /** Keep the most recent [MAX_ROOMS] rooms and [MAX_THREADS_PER_ROOM] threads per room. */
    const val MAX_ROOMS = 25
    const val MAX_THREADS_PER_ROOM = 60

    fun parse(json: String?): ThreadActivityMap {
        if (json.isNullOrBlank()) return emptyMap()
        val rooms = runCatching { Json.parseToJsonElement(json).jsonObject[KEY_ROOMS]?.jsonObject }.getOrNull()
            ?: return emptyMap()
        return rooms.mapNotNull { (roomId, roomElement) ->
            val room = runCatching { roomElement.jsonObject }.getOrNull() ?: return@mapNotNull null
            val entries = room.mapNotNull { (threadId, entryElement) ->
                val entry = runCatching { entryElement.jsonObject }.getOrNull() ?: return@mapNotNull null
                val eventId = (entry[KEY_EVENT_ID] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val ts = (entry[KEY_TS] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
                threadId to ThreadActivity(eventId = eventId, timestamp = ts)
            }.toMap()
            if (entries.isEmpty()) null else roomId to entries
        }.toMap()
    }

    /**
     * Reads [json], merges [entries] into [roomId], prunes, and returns the new document.
     * Other rooms and other threads of this room are preserved (read-modify-write across instances).
     */
    fun update(json: String?, roomId: String, entries: Map<String, ThreadActivity>): String {
        val rooms = parse(json).toMutableMap()
        val room = (rooms[roomId].orEmpty() + entries).toMutableMap()
        if (room.size > MAX_THREADS_PER_ROOM) {
            val keep = room.entries.sortedByDescending { it.value.timestamp }.take(MAX_THREADS_PER_ROOM).map { it.key }.toSet()
            room.keys.retainAll(keep)
        }
        rooms[roomId] = room
        if (rooms.size > MAX_ROOMS) {
            val keep = rooms.entries.sortedByDescending { (_, threads) -> threads.values.maxOf { it.timestamp } }
                .take(MAX_ROOMS).map { it.key }.toSet()
            rooms.keys.retainAll(keep)
        }
        return buildJsonObject {
            put(KEY_ROOMS, buildJsonObject {
                rooms.forEach { (id, threads) ->
                    put(id, buildJsonObject {
                        threads.forEach { (threadId, activity) ->
                            put(threadId, buildJsonObject {
                                put(KEY_EVENT_ID, JsonPrimitive(activity.eventId))
                                put(KEY_TS, JsonPrimitive(activity.timestamp))
                            })
                        }
                    })
                }
            })
        }.toString()
    }
}

