/*
 * Copyright (c) 2026 Element Creations Ltd.
 * Copyright 2026 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.tasks

import dev.zacsweers.metro.ContributesBinding
import io.element.android.features.preferences.impl.DefaultCacheService
import io.element.android.libraries.di.SessionScope
import android.util.Log
import io.element.android.libraries.matrix.api.MatrixClient

/**
 * Deletes the local message search index and recreates the session so that the SDK opens a fresh one.
 *
 * This is the only way to remove events from the index: the Rust SDK exposes no API to remove a single
 * entry, so a redacted message otherwise stays searchable indefinitely (see matrix-rust-sdk#5350, whose
 * redaction-removal task is still unchecked). It also applies a change to the indexing setting, since
 * the index is only opened when the client is created.
 *
 * The index is a plain directory under the session's file directory, so deleting it is safe at any time.
 */
interface NukeSearchIndexUseCase {
    suspend operator fun invoke(): Result<Unit>
}

/** Same tag the matrix layer logs with, so both sides of the operation appear under one filter. */
private const val SEARCH_INDEX_LOG_TAG = "SearchIndexNuke"

@ContributesBinding(SessionScope::class)
class DefaultNukeSearchIndexUseCase(
    private val matrixClient: MatrixClient,
    private val defaultCacheService: DefaultCacheService,
) : NukeSearchIndexUseCase {
    override suspend fun invoke(): Result<Unit> = runCatching {
        Log.i(SEARCH_INDEX_LOG_TAG, "Rebuilding the message search index")
        matrixClient.nukeSearchIndex().getOrThrow()
        // Recreate the session so the SDK opens a fresh index, in the same way the clear cache flow
        // applies its changes. The next start rebuilds the index only if indexing is enabled.
        defaultCacheService.onClearedCache(matrixClient.sessionId)
        Log.i(SEARCH_INDEX_LOG_TAG, "Session recreated, searching will start from an empty index")
        Unit
    }.onFailure {
        Log.e(SEARCH_INDEX_LOG_TAG, "Could not rebuild the message search index", it)
    }
}
