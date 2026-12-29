/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.updates

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UpdaterUrlTest {
    @Test
    fun `accepts a bare host and port`() {
        assertThat(Updater.baseUrl("192.168.8.175:8899")).isEqualTo("http://192.168.8.175:8899")
    }

    @Test
    fun `strips the scheme and a trailing slash`() {
        assertThat(Updater.baseUrl("http://192.168.8.175:8899/")).isEqualTo("http://192.168.8.175:8899")
        assertThat(Updater.baseUrl("  https://host.local:8899  ")).isEqualTo("http://host.local:8899")
    }

    @Test
    fun `accepts a host without a port`() {
        assertThat(Updater.baseUrl("192.168.8.175")).isEqualTo("http://192.168.8.175")
    }

    @Test
    fun `an empty address names the field rather than throwing a parser error`() {
        val e = runCatching { Updater.baseUrl("   ") }.exceptionOrNull()
        assertThat(e).isInstanceOf(IllegalStateException::class.java)
        assertThat(e!!.message).contains("type the host's address")
    }

    @Test
    fun `a non-numeric port is rejected`() {
        val e = runCatching { Updater.baseUrl("192.168.8.175:abc") }.exceptionOrNull()
        assertThat(e).isInstanceOf(IllegalStateException::class.java)
        assertThat(e!!.message).contains("numeric port")
    }

    @Test
    fun `a value that is not an address is rejected`() {
        val e = runCatching { Updater.baseUrl("not an address") }.exceptionOrNull()
        assertThat(e).isInstanceOf(IllegalStateException::class.java)
        assertThat(e!!.message).contains("does not look like an address")
    }
}
