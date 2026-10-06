/*
 * Copyright (c) 2026 Element Creations Ltd.
 * Copyright 2026 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.theme.components.SearchBar
import io.element.android.libraries.designsystem.theme.components.SearchBarResultState
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.components.button.BackButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomSearchView(
    state: RoomSearchState,
    onBackClick: () -> Unit,
    onResultClick: (EventId) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.screen_room_search_title)) },
                navigationIcon = { BackButton(onClick = onBackClick) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            SearchBar(
                queryState = state.queryState,
                active = true,
                onActiveChange = { if (!it) onBackClick() },
                placeHolderTitle = stringResource(R.string.screen_room_search_placeholder),
                showBackButton = false,
                resultState = state.results.toSearchBarResultState(),
            ) {
                // SearchBar renders this lambda only when there are results: one item per message,
                // tap to jump to that message in the room timeline.
                RoomSearchResults(
                    state = state,
                    onResultClick = onResultClick,
                )
            }
        }
    }
}

@Composable
private fun RoomSearchResults(
    state: RoomSearchState,
    onResultClick: (EventId) -> Unit,
) {
    val listState = rememberLazyListState()
    val items = state.results.dataOrNull().orEmpty()

    // Load the next page a little before the end so scrolling does not stall.
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            items.isNotEmpty() && lastVisible >= items.size - 5
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) state.eventSink(RoomSearchEvent.LoadMore)
    }

    if (items.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.screen_room_search_no_results))
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
    ) {
        items(items, key = { it.eventId.value }) { item ->
            ListItem(
                content = {
                    Text(
                        text = item.body,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                supportingContent = { Text(item.formattedTimestamp) },
                modifier = Modifier.clickable { onResultClick(item.eventId) },
            )
        }
    }
}

private fun AsyncData<kotlinx.collections.immutable.ImmutableList<RoomSearchResultItem>>.toSearchBarResultState(): SearchBarResultState<*>
    = when (this) {
        is AsyncData.Uninitialized -> SearchBarResultState.Initial
        is AsyncData.Loading -> SearchBarResultState.Initial
        is AsyncData.Failure -> SearchBarResultState.NoResultsFound
        is AsyncData.Success -> {
            if (data.isEmpty()) SearchBarResultState.NoResultsFound else SearchBarResultState.Results(data)
        }
    }

