/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.room

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.ThreadId

sealed interface CreateTimelineParams {
    data class Focused(val focusedEventId: EventId) : CreateTimelineParams
    data object MediaOnly : CreateTimelineParams
    data class MediaOnlyFocused(val focusedEventId: EventId) : CreateTimelineParams
    data object PinnedOnly : CreateTimelineParams
    data class Threaded(val threadRootEventId: ThreadId) : CreateTimelineParams

    /**
     * A timeline of the messages that can carry a link, used by the Media and files screen's Links
     * list. Distinct from [MediaOnly] because attachment events never contain a link: link text
     * lives in text and notice messages, which [MediaOnly] filters out entirely.
     */
    data object LinkableMessages : CreateTimelineParams
}
