/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.datasource

import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.mediaviewer.impl.model.GroupedMediaItems
import io.element.android.libraries.mediaviewer.impl.model.MediaItem
import io.element.android.tests.testutils.lambda.lambdaError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakeMediaGalleryDataSource(
    initialData: AsyncData<GroupedMediaItems> = AsyncData.Uninitialized,
    private val isReadyResult: () -> Boolean = { true },
    private val startLambda: () -> Unit = { lambdaError() },
    private val loadMoreLambda: (Timeline.PaginationDirection) -> Unit = { lambdaError() },
    private val deleteItemLambda: (EventId) -> Unit = { lambdaError() },
    private val loadMoreLinksLambda: (CoroutineScope) -> Unit = { },
) : MediaGalleryDataSource {
    override fun start(coroutineScope: CoroutineScope) = startLambda()

    private val groupedMediaItemsFlow = MutableStateFlow(initialData)

    override val isReady: Boolean get() = isReadyResult()

    override fun groupedMediaItemsFlow(): Flow<AsyncData<GroupedMediaItems>> {
        return groupedMediaItemsFlow
    }

    suspend fun emitGroupedMediaItems(groupedMediaItems: AsyncData<GroupedMediaItems>) {
        groupedMediaItemsFlow.emit(groupedMediaItems)
    }

    override fun getLastData(): AsyncData<GroupedMediaItems> {
        return groupedMediaItemsFlow.replayCache.firstOrNull() ?: AsyncData.Uninitialized
    }

    override suspend fun loadMore(direction: Timeline.PaginationDirection) {
        loadMoreLambda(direction)
    }

    override suspend fun deleteItem(eventId: EventId) {
        deleteItemLambda(eventId)
    }

    override fun loadMoreLinks(coroutineScope: CoroutineScope) = loadMoreLinksLambda(coroutineScope)
    override val linkItemsFlow: MutableStateFlow<List<MediaItem>> = MutableStateFlow(emptyList())
    override val isLoadingLinksFlow: MutableStateFlow<Boolean> = MutableStateFlow(false)
    override val isLoadingMoreLinksFlow: MutableStateFlow<Boolean> = MutableStateFlow(false)
    override val hasReachedLinksEndFlow: MutableStateFlow<Boolean> = MutableStateFlow(true)
}
