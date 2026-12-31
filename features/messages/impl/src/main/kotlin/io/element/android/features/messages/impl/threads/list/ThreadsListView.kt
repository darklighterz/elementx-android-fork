/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.list

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.threads.ThreadRenameDialog
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.components.dialogs.TextFieldDialog
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.preview.ROOM_NAME
import io.element.android.libraries.designsystem.preview.USER_NAME_ALICE
import io.element.android.libraries.designsystem.theme.components.FilledTextField
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.utils.lazyColumnContentPadding
import io.element.android.libraries.designsystem.utils.scaffoldScrollableContentInsets
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.core.asEventId
import io.element.android.libraries.matrix.api.room.threads.ThreadListItem
import io.element.android.libraries.matrix.api.room.threads.ThreadListItemEvent
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.getAvatarUrl
import io.element.android.libraries.matrix.api.timeline.item.event.getDisambiguatedDisplayName
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay

@Composable
fun ThreadsListView(
    state: ThreadsListState,
    onThreadClick: (ThreadId) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    val description = stringResource(
                        CommonStrings.a11y_threads_in_room,
                        state.roomName,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clearAndSetSemantics {
                            heading()
                            contentDescription = description
                        },
                    ) {
                        Avatar(
                            avatarData = AvatarData(
                                id = state.roomId.value,
                                name = state.roomName,
                                url = state.roomAvatarUrl,
                                size = AvatarSize.CurrentUserTopBar,
                            ),
                            avatarType = AvatarType.Room(
                                heroes = state.heroes,
                                isTombstoned = state.isRoomTombstoned,
                            ),
                            contentDescription = null,
                        )
                        Column {
                            Text(
                                text = stringResource(CommonStrings.common_threads),
                                style = ElementTheme.typography.fontBodyLgMedium,
                                color = ElementTheme.colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = state.roomName,
                                style = ElementTheme.typography.fontBodyXsRegular,
                                color = ElementTheme.colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    BackButton(onBackClick)
                },
                actions = {
                    if (state.isSearchActive || !state.isEmpty) {
                        IconButton(
                            onClick = { state.eventSink(ThreadsListEvent.ToggleSearch) },
                        ) {
                            Icon(
                                imageVector = if (state.isSearchActive) CompoundIcons.Close() else CompoundIcons.Search(),
                                contentDescription = stringResource(
                                    if (state.isSearchActive) {
                                        R.string.screen_threads_list_search_close
                                    } else {
                                        R.string.screen_threads_list_search_title
                                    }
                                ),
                            )
                        }
                    }
                },
                windowInsets = scaffoldScrollableContentInsets,
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.isSearchActive) {
                FilledTextField(
                    value = state.searchQuery,
                    onValueChange = { state.eventSink(ThreadsListEvent.SearchQueryChange(it)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text(stringResource(R.string.screen_threads_list_search_hint)) },
                    singleLine = true,
                )
            }
            if (state.isEmpty) {
                EmptyThreadsList(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                )
            } else if (state.hasNoSearchResults) {
                SearchNoResults(
                    query = state.searchQuery.trim(),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                )
            } else {
            val lazyListState = rememberLazyListState()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = lazyColumnContentPadding,
                state = lazyListState,
            ) {
                if (state.pinnedThreads.isNotEmpty()) {
                    item(key = "pinned-header") {
                        SectionHeader(text = stringResource(R.string.screen_threads_list_pinned_header))
                    }
                    items(state.pinnedThreads, key = { it.item.threadId }) { row ->
                        ThreadListItemRow(
                            threadItem = row,
                            onClick = { threadId ->
                                state.eventSink(ThreadsListEvent.ThreadOpened(threadId))
                                onThreadClick(threadId)
                            },
                            onLongClick = { state.eventSink(ThreadsListEvent.ShowActions(row.item.threadId)) },
                        )
                        HorizontalDivider()
                    }
                }
                itemsIndexed(state.threads, key = { _, row -> row.item.threadId }) { index, row ->
                    ThreadListItemRow(
                        threadItem = row,
                        onClick = { threadId ->
                            state.eventSink(ThreadsListEvent.ThreadOpened(threadId))
                            onThreadClick(threadId)
                        },
                        onLongClick = { state.eventSink(ThreadsListEvent.ShowActions(row.item.threadId)) },
                    )

                    if (index < state.threads.size - 1) {
                        HorizontalDivider()
                    }
                }
                if (state.archivedThreads.isNotEmpty()) {
                    item(key = "archived-header") {
                        ArchivedHeader(
                            count = state.archivedThreads.size,
                            isExpanded = state.showArchived,
                            onClick = { state.eventSink(ThreadsListEvent.ToggleShowArchived) },
                        )
                    }
                    if (state.showArchived) {
                        items(state.archivedThreads, key = { it.item.threadId }) { row ->
                            ThreadListItemRow(
                                threadItem = row,
                                onClick = { threadId ->
                                    state.eventSink(ThreadsListEvent.ThreadOpened(threadId))
                                    onThreadClick(threadId)
                                },
                                onLongClick = { state.eventSink(ThreadsListEvent.ShowActions(row.item.threadId)) },
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }

            ScrollHelper(lazyListState) {
                state.eventSink(ThreadsListEvent.Paginate)
            }
            }
        }

        ThreadActionsSheet(state)
        RenameThreadDialog(state)
    }
}

@Composable
private fun SearchNoResults(query: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.screen_threads_list_search_no_results, query),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun EmptyThreadsList(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            modifier = Modifier.size(48.dp),
            imageVector = CompoundIcons.ThreadsSolid(),
            contentDescription = null,
            tint = ElementTheme.colors.iconSecondary,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.screen_threads_list_empty_title),
            style = ElementTheme.typography.fontBodyLgMedium,
            color = ElementTheme.colors.textPrimary,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.screen_threads_list_empty_subtitle),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        style = ElementTheme.typography.fontBodySmMedium,
        color = ElementTheme.colors.textSecondary,
    )
}

@Composable
private fun ArchivedHeader(
    count: Int,
    isExpanded: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.screen_threads_list_archived_header, count),
            style = ElementTheme.typography.fontBodyLgMedium,
            color = ElementTheme.colors.textPrimary,
        )
        Text(
            text = if (isExpanded) {
                stringResource(R.string.screen_threads_list_hide_archived)
            } else {
                stringResource(R.string.screen_threads_list_show_archived)
            },
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textActionAccent,
        )
    }
}

/**
 * Per-thread actions. Deliberately on the row rather than inside the thread: the list is the surface this
 * feature is about, and a name is only useful where the names are listed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThreadActionsSheet(state: ThreadsListState) {
    val threadId = state.actionsThreadId ?: return
    val row = (state.threads + state.archivedThreads).firstOrNull { it.item.threadId == threadId } ?: return
    ModalBottomSheet(
        onDismissRequest = { state.eventSink(ThreadsListEvent.DismissActions) },
        scrollable = false,
    ) {
        ThreadActionRow(
            icon = { Icon(imageVector = CompoundIcons.Edit(), contentDescription = null) },
            text = stringResource(R.string.screen_threads_list_action_rename),
            onClick = { state.eventSink(ThreadsListEvent.StartRename(threadId)) },
        )
        ThreadActionRow(
            icon = {
                Icon(
                    imageVector = if (row.isPinned) CompoundIcons.PinSolid() else CompoundIcons.Pin(),
                    contentDescription = null,
                )
            },
            text = if (row.isPinned) {
                stringResource(R.string.screen_threads_list_action_unpin)
            } else {
                stringResource(R.string.screen_threads_list_action_pin)
            },
            onClick = { state.eventSink(ThreadsListEvent.TogglePin(threadId)) },
        )
        ThreadActionRow(
            icon = null,
            text = if (row.isUnread) {
                stringResource(R.string.screen_threads_list_action_mark_read)
            } else {
                stringResource(R.string.screen_threads_list_action_mark_unread)
            },
            onClick = {
                state.eventSink(
                    if (row.isUnread) {
                        ThreadsListEvent.MarkRead(threadId)
                    } else {
                        ThreadsListEvent.MarkUnread(threadId)
                    }
                )
            },
        )
        ThreadActionRow(
            icon = null,
            text = if (row.isArchived) {
                stringResource(R.string.screen_threads_list_action_unarchive)
            } else {
                stringResource(R.string.screen_threads_list_action_archive)
            },
            onClick = { state.eventSink(ThreadsListEvent.ToggleArchive(threadId)) },
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ThreadActionRow(
    icon: (@Composable () -> Unit)?,
    text: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        icon?.invoke()
        Text(
            text = text,
            style = ElementTheme.typography.fontBodyLgRegular,
            color = ElementTheme.colors.textPrimary,
        )
    }
}

@Composable
private fun RenameThreadDialog(state: ThreadsListState) {
    val threadId = state.renamingThreadId ?: return
    ThreadRenameDialog(
        currentTitle = state.renamingTitle,
        onSubmit = { title -> state.eventSink(ThreadsListEvent.ConfirmRename(threadId, title)) },
        onDismissRequest = { state.eventSink(ThreadsListEvent.CancelRename) },
    )
}

@Composable
private fun ScrollHelper(
    listState: LazyListState,
    onPaginate: () -> Unit,
) {
    val updatedOnPaginate by rememberUpdatedState(onPaginate)
    val lastVisibleItemIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex + listState.layoutInfo.visibleItemsInfo.size - 1 }
    }
    val shouldPaginate by remember {
        derivedStateOf {
            val canLoadNewItems = listState.isScrollInProgress || listState.layoutInfo.totalItemsCount == 0
            canLoadNewItems && lastVisibleItemIndex >= listState.layoutInfo.totalItemsCount - 1
        }
    }
    LaunchedEffect(shouldPaginate, lastVisibleItemIndex) {
        if (shouldPaginate) {
            updatedOnPaginate()
            delay(400L)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThreadListItemRow(
    threadItem: ThreadListRowItem,
    onClick: (ThreadId) -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .combinedClickable(
                onClick = { onClick(threadItem.item.threadId) },
                onLongClick = onLongClick,
            )
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp, start = 16.dp, end = 16.dp),
    ) {
        val rootEvent = threadItem.item.rootEvent
        val senderProfile = rootEvent.senderProfile
        val senderName = senderProfile.getDisambiguatedDisplayName(rootEvent.senderId)
        Avatar(
            modifier = Modifier.align(Alignment.CenterVertically),
            avatarData = AvatarData(
                id = rootEvent.senderId.value,
                name = senderName,
                url = senderProfile.getAvatarUrl(),
                size = AvatarSize.ThreadsListItem,
            ),
            avatarType = AvatarType.User,
            contentDescription = null,
        )

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.fillMaxWidth()) {
            val hasMentions = false
            val hasUnreadNotifications = threadItem.isUnread

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    // A named thread is titled by its name; otherwise by its sender, as before.
                    text = threadItem.title ?: senderName,
                    style = ElementTheme.typography.fontBodyLgMedium,
                    color = ElementTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (threadItem.isPinned) {
                        Icon(
                            modifier = Modifier.size(14.dp),
                            imageVector = CompoundIcons.PinSolid(),
                            contentDescription = stringResource(R.string.screen_threads_list_a11y_pinned),
                            tint = ElementTheme.colors.textSecondary,
                        )
                    }
                    Text(
                        text = threadItem.formattedTimestamp,
                        style = ElementTheme.typography.fontBodySmRegular,
                        color = if (hasUnreadNotifications || hasMentions) ElementTheme.colors.textActionAccent else ElementTheme.colors.textSecondary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = if (threadItem.title != null) {
                        threadItem.rootEventText?.let { "$senderName: $it" } ?: senderName
                    } else {
                        threadItem.rootEventText.orEmpty()
                    },
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (hasMentions) {
                        Icon(
                            modifier = Modifier.size(14.dp),
                            imageVector = CompoundIcons.Mention(),
                            contentDescription = null,
                            tint = ElementTheme.colors.textActionAccent,
                        )
                    }

                    UnreadIndicatorAtom(
                        size = 14.dp,
                        isVisible = hasUnreadNotifications,
                        count = 0,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${threadItem.item.numberOfReplies}",
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.width(4.dp))

                Icon(
                    modifier = Modifier.size(20.dp),
                    imageVector = CompoundIcons.ThreadsSolid(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconSecondary
                )

                Spacer(modifier = Modifier.width(8.dp))

                threadItem.item.latestEvent?.let { latestEvent ->
                    Avatar(
                        avatarData = AvatarData(
                            id = latestEvent.senderId.value,
                            name = latestEvent.senderProfile.getDisambiguatedDisplayName(latestEvent.senderId),
                            url = latestEvent.senderProfile.getAvatarUrl(),
                            size = AvatarSize.TimelineThreadLatestEventSender,
                        ),
                        avatarType = AvatarType.User,
                        contentDescription = null,
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = threadItem.latestEventText.orEmpty(),
                        style = ElementTheme.typography.fontBodySmRegular,
                        color = ElementTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@PreviewsDayNight
@Composable
internal fun ThreadsListViewPreview() {
    ElementPreview {
        ThreadsListView(
            state = ThreadsListState(
                roomId = RoomId("!room-id:server"),
                roomName = ROOM_NAME,
                roomAvatarUrl = null,
                heroes = persistentListOf(),
                threads = listOf(
                    aThreadListRowItem(threadId = ThreadId("\$thread-1"), title = "Ring twin — GATT mapping", isPinned = true),
                    aThreadListRowItem(threadId = ThreadId("\$thread-2"), title = "Coffer: Dstl scoping"),
                    aThreadListRowItem(threadId = ThreadId("\$thread-3")),
                ).toImmutableList(),
                archivedThreads = listOf(
                    aThreadListRowItem(threadId = ThreadId("\$thread-4"), title = "Old session"),
                ).toImmutableList(),
                showArchived = false,
                actionsThreadId = null,
                renamingThreadId = null,
                renamingTitle = "",
                isRoomTombstoned = false,
                eventSink = {},
            ),
            onThreadClick = {},
            onBackClick = {},
        )
    }
}

@PreviewsDayNight
@Composable
internal fun ThreadsListViewEmptyPreview() {
    ElementPreview {
        ThreadsListView(
            state = ThreadsListState(
                roomId = RoomId("!room-id:server"),
                roomName = ROOM_NAME,
                roomAvatarUrl = null,
                heroes = persistentListOf(),
                threads = persistentListOf(),
                archivedThreads = persistentListOf(),
                showArchived = false,
                actionsThreadId = null,
                renamingThreadId = null,
                renamingTitle = "",
                isRoomTombstoned = false,
                eventSink = {},
            ),
            onThreadClick = {},
            onBackClick = {},
        )
    }
}

@PreviewsDayNight
@Composable
internal fun ThreadListItemRowPreview() {
    ElementPreview {
        ThreadListItemRow(
            threadItem = aThreadListRowItem(),
            onClick = {},
            onLongClick = {},
        )
    }
}

fun aThreadListRowItem(
    threadId: ThreadId = ThreadId("\$a-thread-id"),
    rootEvent: ThreadListItemEvent = aThreadListItemEvent(threadId = threadId),
    latestEvent: ThreadListItemEvent? = aThreadListItemEvent(threadId = threadId),
    numberOfReplies: Long = 42,
    rootEventText: String? = "Hello world!",
    latestEventText: String? = "Hello again!",
    formattedTimestamp: String = "12:34",
    latestTimestamp: Long = 0L,
    title: String? = null,
    isPinned: Boolean = false,
    isArchived: Boolean = false,
) = ThreadListRowItem(
    item = aThreadListItem(
        threadId = threadId,
        rootEvent = rootEvent,
        latestEvent = latestEvent,
        numberOfReplies = numberOfReplies,
    ),
    rootEventText = rootEventText,
    latestEventText = latestEventText,
    formattedTimestamp = formattedTimestamp,
    latestTimestamp = latestTimestamp,
    title = title,
    isPinned = isPinned,
    isArchived = isArchived,
)

fun aThreadListItem(
    threadId: ThreadId = ThreadId("\$a-thread-id"),
    rootEvent: ThreadListItemEvent = aThreadListItemEvent(threadId = threadId),
    latestEvent: ThreadListItemEvent? = aThreadListItemEvent(threadId = threadId),
    numberOfReplies: Long = 42,
) = ThreadListItem(
    rootEvent = rootEvent,
    latestEvent = latestEvent,
    numberOfReplies = numberOfReplies,
)

fun aThreadListItemEvent(
    threadId: ThreadId = ThreadId("\$a-thread-id"),
    senderId: UserId = UserId("@a-user-id:server"),
    senderProfile: ProfileDetails = ProfileDetails.Ready(
        displayName = USER_NAME_ALICE,
        displayNameAmbiguous = false,
        avatarUrl = null,
        displayedStatus = null,
    ),
    isOwn: Boolean = false,
    content: EventContent = MessageContent(
        body = "Hello world!",
        inReplyTo = null,
        isEdited = false,
        threadInfo = null,
        type = TextMessageType("Hello world!", null),
    ),
    timestamp: Long = 0L,
) = ThreadListItemEvent(
    eventId = threadId.asEventId(),
    senderId = senderId,
    senderProfile = senderProfile,
    isOwn = isOwn,
    content = content,
    timestamp = timestamp,
)
