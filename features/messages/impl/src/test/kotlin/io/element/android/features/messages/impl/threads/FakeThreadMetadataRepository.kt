/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads

import io.element.android.features.messages.impl.threads.list.ThreadMetadataMap
import io.element.android.libraries.matrix.api.core.RoomId

class FakeThreadMetadataRepository(
    initial: ThreadMetadataMap = emptyMap(),
) : ThreadMetadataRepository {
    var map: ThreadMetadataMap = initial
        private set
    var updateCalls: Int = 0
        private set

    fun givenMetadata(value: ThreadMetadataMap) {
        map = value
    }

    override suspend fun read(roomId: RoomId): ThreadMetadataMap = map

    override suspend fun update(roomId: RoomId, updated: ThreadMetadataMap): Result<Unit> {
        map = updated
        updateCalls++
        return Result.success(Unit)
    }
}
