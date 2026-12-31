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
    fun `a URL keeps its scheme and loses a trailing slash`() {
        assertThat(Updater.baseUrl("http://192.168.8.175:8899/")).isEqualTo("http://192.168.8.175:8899")
        assertThat(Updater.baseUrl("  https://host.local:8899  ")).isEqualTo("https://host.local:8899")
    }

    @Test
    fun `a bare host appends the manifest path and a full URL is used as typed`() {
        assertThat(Updater.manifestUrl("192.168.0.44:8899")).isEqualTo("http://192.168.0.44:8899/manifest.json")
        assertThat(Updater.manifestUrl("https://host.local:8899/")).isEqualTo("https://host.local:8899/manifest.json")
        assertThat(Updater.manifestUrl("https://raw.githubusercontent.com/darklighterz/elementx-android-fork/main/manifest.json"))
            .isEqualTo("https://raw.githubusercontent.com/darklighterz/elementx-android-fork/main/manifest.json")
    }

    @Test
    fun `a full apk URL in the manifest is used as is, a path is resolved on the source host`() {
        val remote = Updater.Remote(sha256 = "0".repeat(64), bytes = 1, built = "abc", apk = "https://github.com/x/y/releases/download/latest/elementx.apk")
        assertThat(Updater.apkUrl("https://raw.githubusercontent.com/x/y/main/manifest.json", remote)).isEqualTo(remote.apk)
        val lan = remote.copy(apk = "/elementx.apk")
        assertThat(Updater.apkUrl("192.168.0.44:8899", lan)).isEqualTo("http://192.168.0.44:8899/elementx.apk")
    }

    @Test
    fun `accepts a host without a port`() {
        assertThat(Updater.baseUrl("192.168.8.175")).isEqualTo("http://192.168.8.175")
    }

    @Test
    fun `an empty address names the field rather than throwing a parser error`() {
        val e = runCatching { Updater.baseUrl("   ") }.exceptionOrNull()
        assertThat(e).isInstanceOf(IllegalStateException::class.java)
        assertThat(e!!.message).contains("type the update source")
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
