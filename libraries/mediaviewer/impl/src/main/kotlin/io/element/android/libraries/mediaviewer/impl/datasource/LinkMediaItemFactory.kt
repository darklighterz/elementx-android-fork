/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.datasource

import dev.zacsweers.metro.Inject
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.NoticeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.getDisambiguatedDisplayName
import io.element.android.libraries.mediaviewer.impl.model.MediaItem

/**
 * Maps a links-timeline item to the [MediaItem.Link]s it carries, or null when it carries none.
 *
 * Stateless on purpose: the links timeline runs alongside the media timeline, and the shared
 * [TimelineMediaItemsFactory] keeps a single items flow, so it cannot serve both.
 *
 * The links timeline is filtered server-side to TEXT and NOTICE messages, so only date separators and
 * those two message types are expected.
 */
@Inject
class LinkMediaItemFactory(
    private val dateFormatter: DateFormatter,
) {
    fun create(item: MatrixTimelineItem): List<MediaItem.Link> {
        val event = item as? MatrixTimelineItem.Event ?: return emptyList()
        val content = event.event.content
        val type = (content as? io.element.android.libraries.matrix.api.timeline.item.event.MessageContent)?.type
        val body: String
        val formattedBody: String?
        when (type) {
            is TextMessageType -> {
                body = type.body
                formattedBody = type.formatted?.body
            }
            is NoticeMessageType -> {
                body = type.body
                formattedBody = type.formatted?.body
            }
            else -> return emptyList()
        }
        val dateSent = dateFormatter.format(event.event.timestamp, mode = DateFormatterMode.Day)
        val dateSentFull = dateFormatter.format(event.event.timestamp, mode = DateFormatterMode.Full)
        val baseId = event.uniqueId.value
        return LinkExtractor.extract(body = body, formattedBody = formattedBody)
            .mapIndexed { index, url ->
                MediaItem.Link(
                    id = UniqueId("${baseId}_link_$index"),
                    url = url,
                    eventId = event.eventId,
                    senderId = event.event.sender,
                    senderName = event.event.senderProfile.getDisambiguatedDisplayName(event.event.sender),
                    dateSent = dateSent,
                    dateSentFull = dateSentFull,
                )
            }
    }
}
