/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.threads

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.fixtures.aTimelineItemContentFactory
import io.element.android.features.messages.impl.messagesummary.FakeMessageSummaryFormatter
import io.element.android.features.messages.impl.threads.list.ThreadsListEvent
import io.element.android.features.messages.api.threads.ThreadMetadata
import io.element.android.features.messages.api.threads.ThreadMetadataMap
import io.element.android.features.messages.impl.threads.list.ThreadsListPresenter
import io.element.android.features.messages.impl.threads.list.ThreadsListState
import io.element.android.features.messages.impl.threads.list.aThreadListItemEvent
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.threads.ThreadListPaginationStatus
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import kotlinx.coroutines.flow.MutableStateFlow
import io.element.android.features.messages.impl.threads.list.aThreadListItem
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.matrix.test.AN_AVATAR_URL
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_NAME
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.threads.FakeThreadsListService
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.test
import kotlinx.coroutines.test.runCurrent
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ThreadsListPresenterTest {
    @Test
    fun `present - initial state`() = runTest {
        createThreadsListPresenter().test {
            awaitItem().run {
                assertThat(threads).isEmpty()
                assertThat(roomId).isEqualTo(A_ROOM_ID)
                assertThat(roomName).isEqualTo(A_ROOM_NAME)
                assertThat(roomAvatarUrl).isEqualTo(AN_AVATAR_URL)
            }
        }
    }

    @Test
    fun `present - paginate`() = runTest {
        val paginateRecorder = lambdaRecorder<Result<Unit>> { Result.success(Unit) }
        val threadsListService = FakeThreadsListService(paginate = paginateRecorder)
        val room = FakeJoinedRoom(threadsListService = threadsListService)
        createThreadsListPresenter(room).test {
            val initialItem = awaitItem()

            // Pagination is automatically triggered on start, so we should have one call to paginate already
            paginateRecorder.assertions().isCalledOnce()

            initialItem.eventSink(ThreadsListEvent.Paginate)

            // Simulate a pagination result
            threadsListService.emit(listOf(aThreadListItem()))

            // We should have a second call to paginate after the event is sent
            paginateRecorder.assertions().isCalledExactly(2)

            // And we receive the new items (the unread computation emits again once rows land).
            assertThat(consumeItemsUntilPredicate { it.threads.isNotEmpty() }.last().threads).isNotEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - opening the screen resets the service and refetches page one, without clearing rows mid-refresh`() = runTest {
        val resetRecorder = lambdaRecorder<Result<Unit>> { Result.success(Unit) }
        val paginateRecorder = lambdaRecorder<Result<Unit>> { Result.success(Unit) }
        val threadsListService = FakeThreadsListService(
            paginate = paginateRecorder,
            reset = resetRecorder,
        )
        val room = FakeJoinedRoom(threadsListService = threadsListService)
        createThreadsListPresenter(room).test {
            consumeItemsUntilPredicate { it.threads.isEmpty() }
            // The SDK's cached items are stale; the screen must drop them and load page one from the server.
            resetRecorder.assertions().isCalledOnce()
            paginateRecorder.assertions().isCalledOnce()

            threadsListService.emit(listOf(aThreadListItem(threadId = ThreadId("\$t1"))))
            consumeItemsUntilPredicate { it.threads.size == 1 }

            // reset() empties the items mid-refresh: the rows on screen must survive the empty snapshot,
            // i.e. no new state is emitted from it.
            threadsListService.emit(emptyList())
            runCurrent()
            val extra = consumeItemsUntilPredicate<ThreadsListState>(timeout = 100.milliseconds, ignoreTimeoutError = true) { false }
            // Whatever else re-emits (room info, metadata), no state may show the list emptied.
            assertThat(extra.all { it.threads.size == 1 }).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the finder filters by thread title and restores when cleared`() = runTest {
        val alpha = ThreadId("\$thread-alpha")
        val beta = ThreadId("\$thread-beta")
        val metadata = mapOf(
            alpha to ThreadMetadata(title = "Alpha thread"),
            beta to ThreadMetadata(title = "Beta thread"),
        )
        val threadsListService = FakeThreadsListService(
            paginationStatus = MutableStateFlow(ThreadListPaginationStatus.Idle(hasMoreToLoad = false)),
        )
        val room = FakeJoinedRoom(threadsListService = threadsListService)
        createThreadsListPresenter(room = room, metadata = metadata).test {
            consumeItemsUntilPredicate { it.threads.isEmpty() }
            threadsListService.emit(
                listOf(
                    aThreadListItem(threadId = alpha, rootEvent = aThreadListItemEvent(threadId = alpha)),
                    aThreadListItem(threadId = beta, rootEvent = aThreadListItemEvent(threadId = beta)),
                )
            )
            val listed = consumeItemsUntilPredicate { it.threads.size == 2 }.last()
            assertThat(listed.threads.map { it.title }).containsExactly("Alpha thread", "Beta thread")

            listed.eventSink(ThreadsListEvent.ToggleSearch)
            val searching = consumeItemsUntilPredicate { it.isSearchActive }.last()
            assertThat(searching.searchQuery).isEmpty()

            searching.eventSink(ThreadsListEvent.SearchQueryChange("alpha"))
            val filtered = consumeItemsUntilPredicate { it.searchQuery == "alpha" }.last()
            assertThat(filtered.threads.map { it.title }).containsExactly("Alpha thread")
            assertThat(filtered.hasNoSearchResults).isFalse()

            filtered.eventSink(ThreadsListEvent.SearchQueryChange("nothing-matches"))
            val none = consumeItemsUntilPredicate { it.searchQuery == "nothing-matches" }.last()
            assertThat(none.threads).isEmpty()
            assertThat(none.hasNoSearchResults).isTrue()
            assertThat(none.isEmpty).isFalse()

            none.eventSink(ThreadsListEvent.SearchQueryChange(""))
            val restored = consumeItemsUntilPredicate { it.searchQuery.isEmpty() }.last()
            assertThat(restored.threads).hasSize(2)

            restored.eventSink(ThreadsListEvent.ToggleSearch)
            val closed = consumeItemsUntilPredicate { !it.isSearchActive }.last()
            assertThat(closed.threads).hasSize(2)
        }
    }

    @Test
    fun `present - mark as unread, and opening the thread clears the mark`() = runTest {
        val threadId = ThreadId("\$thread-a")
        val threadsListService = FakeThreadsListService(
            paginationStatus = MutableStateFlow(ThreadListPaginationStatus.Idle(hasMoreToLoad = false)),
        )
        val room = FakeJoinedRoom(threadsListService = threadsListService)
        createThreadsListPresenter(room = room).test {
            threadsListService.emit(listOf(aThreadListItem(threadId = threadId, numberOfReplies = 0)))
            val listed = consumeItemsUntilPredicate { it.threads.isNotEmpty() }.last()
            assertThat(listed.threads.single().isUnread).isFalse()

            listed.eventSink(ThreadsListEvent.MarkUnread(threadId))
            val marked = consumeItemsUntilPredicate { it.threads.singleOrNull()?.isUnread == true }.last()
            assertThat(marked.threads.single().isUnread).isTrue()

            marked.eventSink(ThreadsListEvent.ThreadOpened(threadId))
            val opened = consumeItemsUntilPredicate { it.threads.singleOrNull()?.isUnread == false }.last()
            assertThat(opened.threads.single().isUnread).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - opening a thread records a read baseline and clears the unread dot`() = runTest {
        val threadId = ThreadId("\$thread-a")
        val threadsListService = FakeThreadsListService(
            paginationStatus = MutableStateFlow(ThreadListPaginationStatus.Idle(hasMoreToLoad = false)),
        )
        val room = FakeJoinedRoom(threadsListService = threadsListService)
        val repository = FakeThreadMetadataRepository()
        createThreadsListPresenter(room = room, repository = repository).test {
            threadsListService.emit(
                listOf(
                    aThreadListItem(
                        threadId = threadId,
                        numberOfReplies = 1,
                        latestEvent = aThreadListItemEvent(threadId = threadId, timestamp = 1234L),
                    )
                )
            )
            // No thread receipt and no stored baseline: the reply has not been opened.
            val unread = consumeItemsUntilPredicate { it.threads.singleOrNull()?.isUnread == true }.last()
            assertThat(unread.threads.single().isUnread).isTrue()

            unread.eventSink(ThreadsListEvent.ThreadOpened(threadId))
            val opened = consumeItemsUntilPredicate { it.threads.singleOrNull()?.isUnread == false }.last()
            assertThat(opened.threads.single().isUnread).isFalse()
            assertThat(repository.map[threadId]?.readTs).isEqualTo(1234L)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createThreadsListPresenter(
        room: FakeJoinedRoom = FakeJoinedRoom(),
        metadata: ThreadMetadataMap = emptyMap(),
        repository: FakeThreadMetadataRepository = FakeThreadMetadataRepository(metadata),
    ): ThreadsListPresenter {
        // No stored thread metadata in the default fixture: the list must work without it.
        return ThreadsListPresenter(
            room = room,
            threadMetadataRepository = repository,
            threadUnreadCalculator = ThreadUnreadCalculator(FakeMatrixClient(), room, repository),
            timelineItemContentFactory = aTimelineItemContentFactory(),
            messageSummaryFormatter = FakeMessageSummaryFormatter(),
            dateFormatter = FakeDateFormatter(),
        )
    }
}