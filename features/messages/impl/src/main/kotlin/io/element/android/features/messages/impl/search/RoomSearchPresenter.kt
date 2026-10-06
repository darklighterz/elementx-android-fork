/*
 * Copyright (c) 2026 Element Creations Ltd.
 * Copyright 2026 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.eventformatter.api.RoomLatestEventFormatter
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.search.MessageSearch
import io.element.android.libraries.matrix.api.search.MessageSearchPaginationState
import io.element.android.libraries.matrix.api.search.MessageSearchService
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.time.Duration.Companion.milliseconds

/**
 * Searches the messages of a single room, using the local search index.
 *
 * The SDK's search is session-wide and ranked across every room, so the room filter is applied
 * client-side by [MessageSearchService] — see its documentation. A room with few matches can
 * therefore need several pages before its first result surfaces, which is why pagination keeps
 * going while the list is short instead of stopping at the first empty page.
 *
 * Only usable when the index is attached; the caller checks `MatrixClient.isMessageSearchAvailable`
 * before navigating here.
 */
@Inject
class RoomSearchPresenter(
    private val room: JoinedRoom,
    private val matrixClient: MatrixClient,
    private val messageSearchService: MessageSearchService,
    private val latestEventFormatter: RoomLatestEventFormatter,
    private val dateFormatter: DateFormatter,
    private val coroutineDispatchers: CoroutineDispatchers,
) : Presenter<RoomSearchState> {

    @Composable
    override fun present(): RoomSearchState {
        val coroutineScope = rememberCoroutineScope()
        val queryState = remember { TextFieldState() }
        var results: AsyncData<ImmutableList<RoomSearchResultItem>> by remember { mutableStateOf(AsyncData.Uninitialized) }
        // One cursor per screen: the underlying SDK service is stateful and holds a single query.
        val messageSearch: MessageSearch = remember { messageSearchService.createMessageSearch(scope = coroutineScope, roomId = room.roomId) }

        LaunchedEffect(queryState.text) {
            // Debounce so typing does not run a search per keystroke; searching the index is expensive.
            delay(250.milliseconds)
            val query = queryState.text.toString()
            if (query.isEmpty()) {
                results = AsyncData.Uninitialized
                return@LaunchedEffect
            }
            results = AsyncData.Loading(prevData = results.dataOrNull())
            messageSearch.setQuery(query)
                .onFailure { Timber.e(it, "Could not set the room search query") }
        }

        LaunchedEffect(Unit) {
            combine(
                messageSearch.results,
                messageSearch.paginationState,
            ) { results, paginationState -> results to paginationState }
                .collectLatest { (searchResults, paginationState) ->
                    if (queryState.text.isEmpty()) {
                        results = AsyncData.Uninitialized
                        return@collectLatest
                    }
                    val mapped = searchResults.map { result ->
                        val body = latestEventFormatter.format(
                            latestEvent = LatestEventValue.Remote(
                                timestamp = result.timestamp,
                                content = result.content,
                                senderId = result.senderId,
                                senderProfile = result.senderProfile,
                                isOwn = matrixClient.isMe(result.senderId),
                            ),
                            isDmRoom = false,
                        )
                        RoomSearchResultItem(
                            eventId = result.eventId,
                            body = body?.toString().orEmpty(),
                            formattedTimestamp = dateFormatter.format(
                                timestamp = result.timestamp,
                                mode = DateFormatterMode.TimeOrDate,
                                useRelative = true,
                            ),
                        )
                    }.toImmutableList()

                    results = when {
                        mapped.isNotEmpty() -> AsyncData.Success(mapped)
                        paginationState is MessageSearchPaginationState.Loading -> AsyncData.Loading(prevData = results.dataOrNull())
                        paginationState is MessageSearchPaginationState.Idle && paginationState.endReached ->
                            AsyncData.Success(mapped)
                        // Not end-reached and nothing surfaced yet: the room's matches are still
                        // further down the session-wide ranking, so keep loading.
                        else -> AsyncData.Loading(prevData = results.dataOrNull())
                    }
                }
        }

        // The client-side room filter means a page can be entirely other rooms' matches, so keep
        // paginating while the screen still has nothing to show and the index has more to give.
        LaunchedEffect(results, messageSearch) {
            val paginationState = messageSearch.paginationState.value
            val isEmpty = (results.dataOrNull()?.isEmpty() != false)
            val canPaginate = paginationState is MessageSearchPaginationState.Idle && !paginationState.endReached
            if (isEmpty && canPaginate) {
                messageSearch.paginate()
            }
        }

        fun handleEvent(event: RoomSearchEvent) {
            when (event) {
                RoomSearchEvent.ClearQuery -> queryState.clearText()
                RoomSearchEvent.LoadMore -> coroutineScope.launch { messageSearch.paginate() }
            }
        }

        return RoomSearchState(
            queryState = queryState,
            results = results,
            eventSink = ::handleEvent,
        )
    }
}
