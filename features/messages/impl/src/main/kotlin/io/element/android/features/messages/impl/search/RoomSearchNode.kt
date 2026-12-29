/*
 * Copyright (c) 2026 Element Creations Ltd.
 * Copyright 2026 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.search

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.libraries.architecture.NodeInputs
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.inputs
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.ThreadId

@ContributesNode(RoomScope::class)
@AssistedInject
class RoomSearchNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val presenter: RoomSearchPresenter,
) : Node(buildContext, plugins = plugins) {
    interface Callback : Plugin {
        /** Open the result in the room timeline. */
        fun viewInTimeline(eventId: EventId)
    }

    /** When [threadRootId] is set the screen searches inside that thread only. */
    data class Inputs(val threadRootId: ThreadId? = null) : NodeInputs

    private val inputs = inputs<Inputs>()
    private val callback: Callback = callback()

    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present(inputs.threadRootId)
        RoomSearchView(
            state = state,
            onBackClick = ::navigateUp,
            onResultClick = { eventId -> callback.viewInTimeline(eventId) },
            modifier = modifier,
        )
    }
}
