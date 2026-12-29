/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads

import dev.zacsweers.metro.Inject
import io.element.android.features.messages.impl.threads.list.THREAD_METADATA_EVENT_TYPE
import io.element.android.features.messages.impl.threads.list.ThreadMetadataMap
import io.element.android.features.messages.impl.threads.list.ThreadMetadataStore
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId

/**
 * Reads and writes the per-user thread metadata blob (`io.element.android.dan.threads`).
 *
 * A thread has no name, pin or archive flag in the protocol, so those live in the user's account
 * data, keyed room -> root event id. The blob is session-level because the app's MatrixClient
 * exposes only session-level account data. Writes are read-modify-write so another device's rooms
 * survive; last write wins.
 */
@Inject
class ThreadMetadataRepository(
    private val matrixClient: MatrixClient,
) {
    suspend fun read(roomId: RoomId): ThreadMetadataMap {
        return matrixClient.getAccountData(THREAD_METADATA_EVENT_TYPE)
            .getOrNull()
            ?.let { ThreadMetadataStore.parse(it, roomId.value) }
            ?: emptyMap()
    }

    suspend fun update(roomId: RoomId, updated: ThreadMetadataMap): Result<Unit> {
        val current = matrixClient.getAccountData(THREAD_METADATA_EVENT_TYPE).getOrNull()
        return matrixClient.setAccountData(
            eventType = THREAD_METADATA_EVENT_TYPE,
            content = ThreadMetadataStore.update(current, roomId.value, updated),
        )
    }
}
