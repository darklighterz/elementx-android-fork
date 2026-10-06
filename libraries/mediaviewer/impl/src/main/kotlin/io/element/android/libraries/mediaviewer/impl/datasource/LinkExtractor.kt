/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.datasource

/**
 * Extracts HTTP(S) links from a message.
 *
 * The plain `body` is preferred because the formatted (HTML) body duplicates the anchor text and
 * the href, which would yield every link twice. The formatted body is only consulted when the plain
 * body contains no link at all (e.g. an auto-linked bare domain that the plain body stripped).
 *
 * Links are returned in order of first appearance, de-duplicated case-insensitively, with trailing
 * punctuation and unbalanced closing brackets trimmed (markdown-style links often end with `)`).
 */
internal object LinkExtractor {
    private val urlRegex = Regex("""https?://[^\s<>"'`\]]+""", RegexOption.IGNORE_CASE)
    private val hrefRegex = Regex("""href\s*=\s*["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)

    fun extract(body: String, formattedBody: String?): List<String> {
        val fromBody = matchAll(body)
        val fromFormatted = if (fromBody.isEmpty() && formattedBody != null) {
            hrefRegex.findAll(formattedBody).map { it.groupValues[1] }.toList()
        } else {
            emptyList()
        }
        val seen = mutableSetOf<String>()
        return (fromBody + fromFormatted)
            .map { trimTrailingPunctuation(it) }
            .filter { it.isNotEmpty() }
            .filter { seen.add(it.lowercase()) }
    }

    private fun matchAll(text: String): List<String> {
        return urlRegex.findAll(text)
            .map { trimTrailingPunctuation(it.value) }
            .filter { it.isNotEmpty() }
            .toList()
    }

    private fun trimTrailingPunctuation(url: String): String {
        var result = url.trimEnd('.', ',', ';', ':', '!', '?', '\'', '"')
        // Drop a closing bracket only when it has no matching opening bracket inside the url.
        while (result.isNotEmpty() && (result.last() == ')' || result.last() == ']')) {
            val open = if (result.last() == ')') '(' else '['
            if (result.count { it == open } >= result.count { it == result.last() }) break
            result = result.dropLast(1)
        }
        return result
    }
}
