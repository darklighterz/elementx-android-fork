/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.api.threads.ThreadActivity
import io.element.android.features.messages.api.threads.ThreadActivityCodec
import org.junit.Test

class ThreadActivityCodecTest {
    @Test
    fun `parse is total on null, blank and corrupt input`() {
        assertThat(ThreadActivityCodec.parse(null)).isEmpty()
        assertThat(ThreadActivityCodec.parse("")).isEmpty()
        assertThat(ThreadActivityCodec.parse("not json")).isEmpty()
        assertThat(ThreadActivityCodec.parse("{\"rooms\":{\"!r\":{\"\$t\":{\"ts\":5}}}}")).isEmpty()
    }

    @Test
    fun `update merges rooms, keeps other rooms and round-trips`() {
        val first = ThreadActivityCodec.update(null, "!room1", mapOf("\$a" to ThreadActivity("\$a1", 100)))
        val second = ThreadActivityCodec.update(first, "!room2", mapOf("\$b" to ThreadActivity("\$b1", 200)))
        val third = ThreadActivityCodec.update(second, "!room1", mapOf("\$c" to ThreadActivity("\$c1", 300)))

        val parsed = ThreadActivityCodec.parse(third)
        assertThat(parsed["!room1"]?.keys).containsExactly("\$a", "\$c")
        assertThat(parsed["!room2"]?.get("\$b")).isEqualTo(ThreadActivity("\$b1", 200))
    }

    @Test
    fun `update caps threads per room, keeping the newest`() {
        val entries = (1..(ThreadActivityCodec.MAX_THREADS_PER_ROOM + 5)).associate { i ->
            "\$t$i" to ThreadActivity("\$e$i", i.toLong())
        }
        val json = ThreadActivityCodec.update(null, "!room", entries)
        val parsed = ThreadActivityCodec.parse(json)["!room"].orEmpty()
        assertThat(parsed).hasSize(ThreadActivityCodec.MAX_THREADS_PER_ROOM)
        assertThat(parsed["\$t1"]).isNull()
        assertThat(parsed["\$t" + (ThreadActivityCodec.MAX_THREADS_PER_ROOM + 5)]).isNotNull()
    }
}
