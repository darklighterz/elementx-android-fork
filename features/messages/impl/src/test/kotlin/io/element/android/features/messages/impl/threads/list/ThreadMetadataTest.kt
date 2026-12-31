/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.list

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.api.threads.ThreadMetadata
import io.element.android.features.messages.api.threads.ThreadMetadataStore
import io.element.android.features.messages.api.threads.clearMarkedUnread
import io.element.android.features.messages.api.threads.markUnread
import io.element.android.features.messages.api.threads.toggleArchived
import io.element.android.features.messages.api.threads.togglePinned
import io.element.android.features.messages.api.threads.withTitle
import io.element.android.libraries.matrix.api.core.ThreadId
import org.junit.Test

private val ROOM_ID = "!room:example.org"
private val OTHER_ROOM_ID = "!other:example.org"
private val THREAD_A = ThreadId("\$thread-a")
private val THREAD_B = ThreadId("\$thread-b")

class ThreadMetadataTest {
    @Test
    fun `parse - null or blank account data yields no metadata`() {
        assertThat(ThreadMetadataStore.parse(null, ROOM_ID)).isEmpty()
        assertThat(ThreadMetadataStore.parse("", ROOM_ID)).isEmpty()
    }

    @Test
    fun `parse - corrupt account data yields no metadata instead of throwing`() {
        assertThat(ThreadMetadataStore.parse("not json at all", ROOM_ID)).isEmpty()
        assertThat(ThreadMetadataStore.parse("""{"rooms": 42}""", ROOM_ID)).isEmpty()
        // A non-object title must be dropped rather than crash the list.
        val corruptTitle = ThreadMetadataStore
            .update(null, ROOM_ID, mapOf(THREAD_A to ThreadMetadata(title = "x")))
            .replace("\"title\":\"x\"", "\"title\":{\"a\":1}")
        assertThat(ThreadMetadataStore.parse(corruptTitle, ROOM_ID).values.single().title).isNull()
        // A malformed thread id must be skipped, not thrown out of (ThreadId validates in debug builds).
        assertThat(ThreadMetadataStore.parse("""{"rooms":{"!room:example.org":{"not-a-thread-id":{"title":"x"}}}}""", ROOM_ID)).isEmpty()
    }

    @Test
    fun `update then parse - round trips title, pin, archive, unread mark and read timestamp`() {
        val metadata = mapOf(
            THREAD_A to ThreadMetadata(title = "Ring twin — GATT mapping", isPinned = true),
            THREAD_B to ThreadMetadata(isArchived = true, markedUnread = true, readTs = 1_234L),
        )

        val json = ThreadMetadataStore.update(json = null, roomId = ROOM_ID, metadata = metadata)

        assertThat(ThreadMetadataStore.parse(json, ROOM_ID)).isEqualTo(metadata)
        // A blank title is the same as no title, so nothing is stored for a thread with no metadata.
        val blank = ThreadMetadataStore.update(null, ROOM_ID, mapOf(THREAD_A to ThreadMetadata(title = "   ")))
        assertThat(ThreadMetadataStore.parse(blank, ROOM_ID)).isEmpty()
    }

    @Test
    fun `update - preserves rooms written by another instance`() {
        val first = ThreadMetadataStore.update(
            json = null,
            roomId = OTHER_ROOM_ID,
            metadata = mapOf(THREAD_A to ThreadMetadata(title = "Elsewhere")),
        )

        val second = ThreadMetadataStore.update(
            json = first,
            roomId = ROOM_ID,
            metadata = mapOf(THREAD_B to ThreadMetadata(title = "Here")),
        )

        assertThat(ThreadMetadataStore.parse(second, OTHER_ROOM_ID)).containsExactly(
            THREAD_A, ThreadMetadata(title = "Elsewhere"),
        )
        assertThat(ThreadMetadataStore.parse(second, ROOM_ID)).containsExactly(
            THREAD_B, ThreadMetadata(title = "Here"),
        )
    }

    @Test
    fun `map helpers - toggle back to the default removes the entry`() {
        val pinned = emptyMap<ThreadId, ThreadMetadata>().togglePinned(THREAD_A)
        assertThat(pinned).containsExactly(THREAD_A, ThreadMetadata(isPinned = true))
        assertThat(pinned.togglePinned(THREAD_A)).isEmpty()

        val archived = emptyMap<ThreadId, ThreadMetadata>().toggleArchived(THREAD_A)
        assertThat(archived.toggleArchived(THREAD_A)).isEmpty()

        val titled = emptyMap<ThreadId, ThreadMetadata>().withTitle(THREAD_A, "  Named  ")
        assertThat(titled).containsExactly(THREAD_A, ThreadMetadata(title = "Named"))
        assertThat(titled.withTitle(THREAD_A, "")).isEmpty()

        val unread = emptyMap<ThreadId, ThreadMetadata>().markUnread(THREAD_A)
        assertThat(unread).containsExactly(THREAD_A, ThreadMetadata(markedUnread = true))
        assertThat(unread.clearMarkedUnread(THREAD_A)).isEmpty()
    }

    @Test
    fun `splitForDisplay - pinned section first, every section by date of last message`() {
        val rows = listOf(
            aThreadListRowItem(threadId = ThreadId("\$t1"), latestTimestamp = 300),
            aThreadListRowItem(threadId = ThreadId("\$t2"), latestTimestamp = 100, isPinned = true),
            aThreadListRowItem(threadId = ThreadId("\$t3"), latestTimestamp = 200),
            aThreadListRowItem(threadId = ThreadId("\$t4"), latestTimestamp = 400, isArchived = true),
            aThreadListRowItem(threadId = ThreadId("\$t5"), latestTimestamp = 500, isArchived = true),
            aThreadListRowItem(threadId = ThreadId("\$t6"), latestTimestamp = 250, isPinned = true),
        )

        val sections = rows.splitForDisplay()

        // Pinned first, newest-last-message first inside the section; the rest by date; archived apart.
        assertThat(sections.pinned.map { it.item.threadId.value }).containsExactly("\$t6", "\$t2").inOrder()
        assertThat(sections.active.map { it.item.threadId.value }).containsExactly("\$t1", "\$t3").inOrder()
        assertThat(sections.archived.map { it.item.threadId.value }).containsExactly("\$t5", "\$t4").inOrder()
    }
}
