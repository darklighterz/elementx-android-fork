/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.list

import io.element.android.libraries.matrix.api.core.ThreadId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Client-side metadata for a thread.
 *
 * Matrix has no thread object: a thread is the set of events related to a root event, and it carries no
 * name, no pin, no archive flag. Without a name a thread is titled by the first line of its root message,
 * so a session started with "ok" is unfindable a week later. These three fields are the difference between
 * a reply chain and a durable session, so they are kept client-side in the user's account data, which
 * syncs to every device and survives reinstalls.
 */
data class ThreadMetadata(
    val title: String? = null,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    /**
     * Set by "Mark as unread" and cleared by opening the thread or marking it read. Receipts can only move
     * forward, so an explicitly unread thread needs this client-side flag on top of the receipt-derived
     * unread state; it syncs with the rest of the blob.
     */
    val markedUnread: Boolean = false,
    /**
     * Timestamp of the newest event the user opened this thread at (or marked it read at). The unread
     * baseline is the newer of this and the thread's own read receipt, so a thread opened in this client
     * stays read even if the receipt send fails or the server has not echoed it yet. Never derived from the
     * room's main-timeline receipt: that is advanced by simply reading the room, which is exactly the
     * moment a thread reply must NOT be considered read.
     */
    val readTs: Long? = null,
) {
    val isDefault: Boolean get() = title.isNullOrBlank() && !isPinned && !isArchived && !markedUnread && readTs == null
}

/** Account data event type holding [ThreadMetadata] for every room of the logged-in user. */
internal const val THREAD_METADATA_EVENT_TYPE = "io.element.android.dan.threads"

typealias ThreadMetadataMap = Map<ThreadId, ThreadMetadata>

/**
 * JSON codec for [THREAD_METADATA_EVENT_TYPE].
 *
 * Shape: `{"rooms":{"<room_id>":{"<root_event_id>":{"title":"…","pinned":true,"archived":false}}}}`.
 * One global blob rather than room account data because the app's `MatrixClient` exposes account data
 * only at the session level; [update] reads the existing blob first so rooms written by another instance
 * are preserved.
 *
 * Every entry point is total: corrupt or foreign account data degrades to "no metadata" instead of
 * crashing the thread list.
 */
internal object ThreadMetadataStore {
    private const val KEY_ROOMS = "rooms"
    private const val KEY_TITLE = "title"
    private const val KEY_PINNED = "pinned"
    private const val KEY_ARCHIVED = "archived"
    private const val KEY_UNREAD = "unread"
    private const val KEY_READ_TS = "readTs"

    fun parse(json: String?, roomId: String): ThreadMetadataMap {
        if (json.isNullOrBlank()) return emptyMap()
        val rooms = runCatching { Json.parseToJsonElement(json).jsonObject[KEY_ROOMS]?.jsonObject }.getOrNull()
            ?: return emptyMap()
        val room = rooms[roomId]?.jsonObject ?: return emptyMap()
        return room.mapNotNull { (eventId, element) ->
            val content = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            // A malformed key must not take the whole list down (ThreadId validates in debug builds).
            val threadId = runCatching { ThreadId(eventId) }.getOrNull() ?: return@mapNotNull null
            threadId to ThreadMetadata(
                title = content[KEY_TITLE].asStringOrNull(),
                isPinned = content[KEY_PINNED].asBooleanOrNull() == true,
                isArchived = content[KEY_ARCHIVED].asBooleanOrNull() == true,
                markedUnread = content[KEY_UNREAD].asBooleanOrNull() == true,
                readTs = content[KEY_READ_TS].asLongOrNull(),
            )
        }.toMap()
    }

    fun update(json: String?, roomId: String, metadata: ThreadMetadataMap): String {
        val existingRooms = runCatching {
            json?.let { Json.parseToJsonElement(it).jsonObject[KEY_ROOMS]?.jsonObject }
        }.getOrNull()
        val root = buildJsonObject {
            put(KEY_ROOMS, buildJsonObject {
                existingRooms?.forEach { (otherRoomId, value) ->
                    if (otherRoomId != roomId) put(otherRoomId, value)
                }
                put(roomId, buildJsonObject {
                    metadata.filterValues { !it.isDefault }.forEach { (threadId, value) ->
                        put(threadId.value, buildJsonObject {
                            value.title?.takeIf { it.isNotBlank() }?.let { put(KEY_TITLE, JsonPrimitive(it)) }
                            if (value.isPinned) put(KEY_PINNED, JsonPrimitive(true))
                            if (value.isArchived) put(KEY_ARCHIVED, JsonPrimitive(true))
                            if (value.markedUnread) put(KEY_UNREAD, JsonPrimitive(true))
                            value.readTs?.let { put(KEY_READ_TS, JsonPrimitive(it)) }
                        })
                    }
                })
            })
        }
        return root.toString()
    }
}

// `as?` rather than the `jsonPrimitive` accessor: that accessor throws on a non-primitive, and account
// data is user-writable, so a malformed entry must degrade to "no value" instead of failing the list.
private fun JsonElement?.asStringOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull

private fun JsonElement?.asBooleanOrNull(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull

private fun JsonElement?.asLongOrNull(): Long? = (this as? JsonPrimitive)?.longOrNull

fun ThreadMetadataMap.withTitle(threadId: ThreadId, title: String): ThreadMetadataMap = mutate(threadId) {
    it.copy(title = title.trim().ifBlank { null })
}

fun ThreadMetadataMap.togglePinned(threadId: ThreadId): ThreadMetadataMap = mutate(threadId) {
    it.copy(isPinned = !it.isPinned)
}

fun ThreadMetadataMap.toggleArchived(threadId: ThreadId): ThreadMetadataMap = mutate(threadId) {
    it.copy(isArchived = !it.isArchived)
}

/** Mark a thread unread: it stays unread until it is opened or explicitly marked read. */
fun ThreadMetadataMap.markUnread(threadId: ThreadId): ThreadMetadataMap = mutate(threadId) {
    it.copy(markedUnread = true)
}

/** Drop the explicit unread mark (a read receipt is what actually advances the receipt-derived state). */
fun ThreadMetadataMap.clearMarkedUnread(threadId: ThreadId): ThreadMetadataMap = mutate(threadId) {
    it.copy(markedUnread = false)
}

/**
 * Record that the thread was read up to [timestamp]. Monotonic: an older timestamp never moves the baseline
 * backwards, so a late-loaded thread cannot re-flag messages that were already read.
 */
fun ThreadMetadataMap.withReadTs(threadId: ThreadId, timestamp: Long): ThreadMetadataMap = mutate(threadId) {
    it.copy(readTs = maxOf(it.readTs ?: 0L, timestamp))
}

private fun ThreadMetadataMap.mutate(
    threadId: ThreadId,
    transform: (ThreadMetadata) -> ThreadMetadata,
): ThreadMetadataMap {
    val updated = transform(this[threadId] ?: ThreadMetadata())
    return if (updated.isDefault) this - threadId else this + (threadId to updated)
}

/**
 * Splits rows into the two sections the list shows and orders each one **by the date of the thread's last
 * message**, newest first. Pinning marks a thread (pin icon) but does not lift it above a more recent one:
 * the list answers "what was worked on last", and a pin that reordered it would make the date column lie.
 */
internal fun List<ThreadListRowItem>.splitForDisplay(): ThreadSections {
    val byLastMessage = compareByDescending<ThreadListRowItem> { it.latestTimestamp }
    return ThreadSections(
        active = filterNot { it.isArchived }.sortedWith(byLastMessage),
        archived = filter { it.isArchived }.sortedWith(byLastMessage),
    )
}

internal data class ThreadSections(
    val active: List<ThreadListRowItem>,
    val archived: List<ThreadListRowItem>,
)
