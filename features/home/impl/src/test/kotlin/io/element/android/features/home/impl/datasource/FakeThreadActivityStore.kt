/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import io.element.android.features.messages.api.threads.ThreadActivityStore
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakeThreadActivityStore : ThreadActivityStore {
    private val _version = MutableStateFlow(0L)
    override val version: StateFlow<Long> = _version
    val timestamps = mutableMapOf<String, Long>()

    override fun timestampFor(threadId: ThreadId, latestEventId: EventId): Long? = timestamps[threadId.value]

    override suspend fun resolve(roomId: RoomId, items: List<ThreadListItem>) = Unit

    fun emit() {
        _version.value = _version.value + 1
    }
}
