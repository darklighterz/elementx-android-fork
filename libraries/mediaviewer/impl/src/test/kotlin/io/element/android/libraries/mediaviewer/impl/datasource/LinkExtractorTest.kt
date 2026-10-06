/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.datasource

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LinkExtractorTest {
    @Test
    fun `extracts a single link`() {
        assertThat(LinkExtractor.extract("see https://example.org/page", null))
            .containsExactly("https://example.org/page")
    }

    @Test
    fun `extracts links in order of appearance`() {
        val body = "first https://a.example then https://b.example"
        assertThat(LinkExtractor.extract(body, null))
            .containsExactly("https://a.example", "https://b.example")
            .inOrder()
    }

    @Test
    fun `de-duplicates case insensitively`() {
        val body = "https://Example.org/x and https://example.org/x"
        assertThat(LinkExtractor.extract(body, null))
            .containsExactly("https://Example.org/x")
    }

    @Test
    fun `trims trailing punctuation`() {
        assertThat(LinkExtractor.extract("(https://example.org/a).", null))
            .containsExactly("https://example.org/a")
    }

    @Test
    fun `keeps balanced closing bracket that is part of the url`() {
        assertThat(LinkExtractor.extract("see https://en.wikipedia.org/wiki/Foo_(bar)", null))
            .containsExactly("https://en.wikipedia.org/wiki/Foo_(bar)")
    }

    @Test
    fun `ignores non http schemes`() {
        assertThat(LinkExtractor.extract("mailto:a@b.c ftp://example.org", null)).isEmpty()
    }

    @Test
    fun `falls back to the formatted body when the plain body carries no link`() {
        val formatted = """<a href="https://example.org/auto">example.org</a>"""
        assertThat(LinkExtractor.extract("example.org", formatted))
            .containsExactly("https://example.org/auto")
    }

    @Test
    fun `does not double count when the plain body already has the link`() {
        val body = "https://example.org/x"
        val formatted = """<a href="https://example.org/x">link</a>"""
        assertThat(LinkExtractor.extract(body, formatted))
            .containsExactly("https://example.org/x")
    }
}
