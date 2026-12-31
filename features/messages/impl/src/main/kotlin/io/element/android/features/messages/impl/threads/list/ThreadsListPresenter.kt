/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.features.messages.api.threads.ThreadMetadata
import io.element.android.features.messages.api.threads.ThreadMetadataMap
import io.element.android.features.messages.api.threads.clearMarkedUnread
import io.element.android.features.messages.api.threads.ThreadActivityStore
import io.element.android.features.messages.api.threads.latestTimestamp
import io.element.android.features.messages.api.threads.markUnread
import io.element.android.features.messages.api.threads.resolvedLatestTimestamp
import io.element.android.features.messages.api.threads.toggleArchived
import io.element.android.features.messages.api.threads.togglePinned
import io.element.android.features.messages.api.threads.withReadTs
import io.element.android.features.messages.api.threads.withTitle
import io.element.android.features.messages.impl.timeline.factories.event.TimelineItemContentFactory
import io.element.android.features.messages.impl.utils.messagesummary.MessageSummaryFormatter
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.features.messages.impl.threads.ThreadMetadataRepository
import io.element.android.features.messages.impl.threads.ThreadUnreadCalculator
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.threads.ThreadListPaginationStatus
import io.element.android.libraries.matrix.api.timeline.ReceiptType
import io.element.android.libraries.matrix.ui.model.getAvatarData
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Presents the thread list of a room as a durable index rather than a recency feed.
 *
 * Names, pins and the archive flag come from client-side account data (see [ThreadMetadataStore]) because
 * the Matrix protocol gives a thread no name of its own; without that, a row is titled by the first line of
 * its root message and cannot be found again once the room moves on.
 */
@Inject
class ThreadsListPresenter(
    private val room: JoinedRoom,
    private val threadMetadataRepository: ThreadMetadataRepository,
    private val threadUnreadCalculator: ThreadUnreadCalculator,
    private val threadActivityStore: ThreadActivityStore,
    private val timelineItemContentFactory: TimelineItemContentFactory,
    private val messageSummaryFormatter: MessageSummaryFormatter,
    private val dateFormatter: DateFormatter,
) : Presenter<ThreadsListState> {
    @Composable
    override fun present(): ThreadsListState {
        val coroutineScope = rememberCoroutineScope()
        val threadsListService = room.threadsListService
        val roomId = room.roomId

        var metadata by remember { mutableStateOf<ThreadMetadataMap>(emptyMap()) }
        var showArchived by remember { mutableStateOf(false) }
        var actionsThreadId by remember { mutableStateOf<ThreadId?>(null) }
        var renamingThreadId by remember { mutableStateOf<ThreadId?>(null) }
        var isSearchActive by remember { mutableStateOf(false) }
        var searchQuery by remember { mutableStateOf("") }
        // Threads read or opened in this screen session, so the dot clears before the next list emission
        // brings a fresh receipt; reset whenever the rows change (a new message must re-flag them).
        var locallyRead by remember { mutableStateOf(emptySet<ThreadId>()) }

        LaunchedEffect(threadMetadataRepository, roomId) {
            metadata = threadMetadataRepository.read(roomId)
        }

        // The SDK's latest-event timestamp is clamped to the thread root, so the true last-activity
        // timestamp comes from the activity store; key the rows on it so resolved values repaint and the
        // next batch of unresolved threads is looked up.
        val activityVersion by threadActivityStore.version.collectAsState()

        // Load page one once per screen visit; the row mapping below re-runs when a timestamp resolves.
        LaunchedEffect(threadsListService) {
            threadsListService.paginate()
        }

        val rows by produceState(initialValue = persistentListOf(), key1 = threadsListService, key2 = activityVersion) {
            threadsListService.subscribeToItemUpdates()
                .collect { items ->
                    Timber.d("Received thread list update with ${items.size} items")
                    launch { threadActivityStore.resolve(roomId, items) }
                    value = items.map { item ->
                        val rootTimelineEvent = item.rootEvent.content?.let {
                            timelineItemContentFactory.create(
                                itemContent = it,
                                eventId = item.rootEvent.eventId,
                                isEditable = false,
                                sender = item.rootEvent.senderId,
                                senderProfile = item.rootEvent.senderProfile,
                            )
                        }
                        val rootEventText = rootTimelineEvent?.let { messageSummaryFormatter.format(it) }

                        val latestTimelineEvent = item.latestEvent?.content?.let {
                            timelineItemContentFactory.create(
                                itemContent = it,
                                eventId = item.latestEvent!!.eventId,
                                isEditable = false,
                                sender = item.latestEvent!!.senderId,
                                senderProfile = item.latestEvent!!.senderProfile,
                            )
                        }
                        val latestEventText = latestTimelineEvent?.let { messageSummaryFormatter.format(it) }

                        val resolvedTimestamp = item.resolvedLatestTimestamp(threadActivityStore)
                        val latestTimestamp = resolvedTimestamp ?: item.latestTimestamp()

                        val formattedTimestamp = dateFormatter.format(
                            timestamp = latestTimestamp,
                            mode = DateFormatterMode.TimeOrDate,
                            useRelative = true,
                        )

                        ThreadListRowItem(
                            item = item,
                            rootEventText = rootEventText,
                            latestEventText = latestEventText,
                            formattedTimestamp = formattedTimestamp,
                            latestTimestamp = latestTimestamp,
                            activityResolved = resolvedTimestamp != null,
                        )
                    }.toImmutableList()
                }
        }

        val paginationStatus by produceState<ThreadListPaginationStatus>(
            initialValue = ThreadListPaginationStatus.Idle(hasMoreToLoad = true),
            key1 = threadsListService
        ) {
            threadsListService
                .subscribeToPaginationUpdates()
                .collect { value = it }
        }

        // Unread is computed from receipts on every list emission (never cached), because the
        // SDK's thread list item has no unread flag.
        val unreadThreadIds by produceState(initialValue = emptySet<ThreadId>(), key1 = rows) {
            locallyRead = emptySet()
            value = threadUnreadCalculator.unreadThreadIds(rows.map { it.item })
        }

        val roomInfo by room.roomInfoFlow.collectAsState()

        val heroes by remember {
            derivedStateOf { roomInfo.heroes.map { it.getAvatarData(AvatarSize.CurrentUserTopBar) }.toImmutableList() }
        }

        // Merge the client-side metadata in, then split into the sections the list renders.
        val allSections = remember(rows, metadata, unreadThreadIds, locallyRead) {
            rows.map { row ->
                val threadMetadata = metadata[row.item.threadId] ?: ThreadMetadata()
                val threadId = row.item.threadId
                row.copy(
                    title = threadMetadata.title,
                    isPinned = threadMetadata.isPinned,
                    isArchived = threadMetadata.isArchived,
                    // Unread while the newest event is past the read receipt (or the thread was explicitly
                    // marked unread), unless this screen session has already read/opened it.
                    isUnread = threadMetadata.markedUnread || (threadId in unreadThreadIds && threadId !in locallyRead),
                )
            }.splitForDisplay(byTimestamp = rows.all { it.activityResolved })
        }

        // The finder filters the split sections (pinned ordering is preserved), matching the name,
        // the root text and the last reply.
        val sections = remember(allSections, searchQuery, isSearchActive) {
            val query = searchQuery.trim()
            if (!isSearchActive || query.isEmpty()) {
                allSections
            } else {
                ThreadSections(
                    pinned = allSections.pinned.filter { it.matches(query) },
                    active = allSections.active.filter { it.matches(query) },
                    archived = allSections.archived.filter { it.matches(query) },
                )
            }
        }

        fun saveMetadata(updated: ThreadMetadataMap) {
            metadata = updated
            coroutineScope.launch {
                threadMetadataRepository.update(roomId, updated)
                    .onFailure { Timber.w(it, "Failed to save thread metadata") }
            }
        }

        fun handleEvent(event: ThreadsListEvent) {
            when (event) {
                ThreadsListEvent.Paginate -> if ((paginationStatus as? ThreadListPaginationStatus.Idle)?.hasMoreToLoad == true) {
                    coroutineScope.launch {
                        Timber.d("Paginating thread list: $paginationStatus")
                        threadsListService.paginate()
                            .onFailure { Timber.w(it, "Failed to paginate thread list") }
                    }
                } else {
                    Timber.d("Not paginating, current status: $paginationStatus")
                }
                is ThreadsListEvent.ShowActions -> actionsThreadId = event.threadId
                ThreadsListEvent.DismissActions -> actionsThreadId = null
                is ThreadsListEvent.StartRename -> {
                    actionsThreadId = null
                    renamingThreadId = event.threadId
                }
                ThreadsListEvent.CancelRename -> renamingThreadId = null
                is ThreadsListEvent.ConfirmRename -> {
                    renamingThreadId = null
                    saveMetadata(metadata.withTitle(event.threadId, event.title))
                }
                is ThreadsListEvent.TogglePin -> {
                    actionsThreadId = null
                    saveMetadata(metadata.togglePinned(event.threadId))
                }
                is ThreadsListEvent.ToggleArchive -> {
                    actionsThreadId = null
                    saveMetadata(metadata.toggleArchived(event.threadId))
                }
                ThreadsListEvent.ToggleShowArchived -> showArchived = !showArchived
                is ThreadsListEvent.MarkUnread -> {
                    actionsThreadId = null
                    locallyRead = locallyRead - event.threadId
                    saveMetadata(metadata.markUnread(event.threadId))
                }
                is ThreadsListEvent.MarkRead -> {
                    actionsThreadId = null
                    locallyRead = locallyRead + event.threadId
                    val threadId = event.threadId
                    val row = rows.firstOrNull { it.item.threadId == threadId }
                    val latestEventId = row?.item?.latestEvent?.eventId
                    var updated = metadata
                    if (updated[threadId]?.markedUnread == true) updated = updated.clearMarkedUnread(threadId)
                    // No row (e.g. the thread scrolled out of the loaded pages): do not write a 0 baseline,
                    // which would leave the thread unread forever; the receipt below still advances.
                    if (row != null) updated = updated.withReadTs(threadId, row.latestTimestamp)
                    if (updated != metadata) saveMetadata(updated)
                    if (latestEventId != null) {
                        coroutineScope.launch {
                            room.sendReadReceipt(threadId = threadId, eventId = latestEventId, receiptType = ReceiptType.READ)
                                .onFailure { Timber.w(it, "Failed to send read receipt for thread $threadId") }
                        }
                    }
                }
                is ThreadsListEvent.ThreadOpened -> {
                    locallyRead = locallyRead + event.threadId
                    val threadId = event.threadId
                    val latestTimestamp = rows.firstOrNull { it.item.threadId == threadId }?.latestTimestamp
                    var updated = metadata
                    if (updated[threadId]?.markedUnread == true) updated = updated.clearMarkedUnread(threadId)
                    if (latestTimestamp != null) updated = updated.withReadTs(threadId, latestTimestamp)
                    if (updated != metadata) saveMetadata(updated)
                }
                ThreadsListEvent.ToggleSearch -> {
                    isSearchActive = !isSearchActive
                    if (!isSearchActive) searchQuery = ""
                    if (isSearchActive) {
                        coroutineScope.launch {
                            // The finder should cover the whole room, not only the pages scrolled
                            // so far: drain up to 10 pages (each paginate is an FFI round trip).
                            var pages = 0
                            while (pages < 10) {
                                val idle = paginationStatus as? ThreadListPaginationStatus.Idle ?: break
                                if (!idle.hasMoreToLoad) break
                                if (threadsListService.paginate().isFailure) break
                                pages++
                            }
                        }
                    }
                }
                is ThreadsListEvent.SearchQueryChange -> searchQuery = event.query
            }
        }

        return ThreadsListState(
            pinnedThreads = sections.pinned.toImmutableList(),
            threads = sections.active.toImmutableList(),
            archivedThreads = sections.archived.toImmutableList(),
            showArchived = showArchived,
            isSearchActive = isSearchActive,
            searchQuery = searchQuery,
            actionsThreadId = actionsThreadId,
            renamingThreadId = renamingThreadId,
            renamingTitle = renamingThreadId?.let { metadata[it]?.title }.orEmpty(),
            roomId = roomId,
            roomName = roomInfo.name ?: roomId.value,
            roomAvatarUrl = roomInfo.avatarUrl,
            isRoomTombstoned = roomInfo.successorRoom != null,
            heroes = heroes,
            eventSink = ::handleEvent,
        )
    }
}
