/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.updates

import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.testWithLifecycleOwner
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.File

class UpdatesPresenterTest {
    @Test
    fun `present - shows the installed build and the default host, with nothing to download`() = runTest {
        createUpdatesPresenter(FakeAppUpdater()).testWithLifecycleOwner {
            val state = consumeItemsUntilPredicate { it.installedSha != null }.last()
            assertThat(state.host).isEqualTo(UpdatesPresenter.DEFAULT_HOST)
            assertThat(state.installedSha).isEqualTo("aaaa1111aaaa")
            assertThat(state.isNewer).isFalse()
            assertThat(state.remote).isNull()
        }
    }

    @Test
    fun `present - a different served build is newer after Check`() = runTest {
        val updater = FakeAppUpdater()
        createUpdatesPresenter(updater).testWithLifecycleOwner {
            val initial = consumeItemsUntilPredicate { it.installedSha != null }.last()
            initial.eventSink(UpdatesEvent.Check)
            val checked = consumeItemsUntilPredicate { it.remote != null && !it.isChecking }.last()
            assertThat(checked.isNewer).isTrue()
            assertThat(checked.remote!!.sha256).isEqualTo("bbbb2222bbbb")
            assertThat(checked.error).isNull()
        }
    }

    @Test
    fun `present - the same served sha is not newer`() = runTest {
        val updater = FakeAppUpdater(
            checkResult = Result.success(Updater.Remote("aaaa1111aaaa", 100, "abc", "/elementx.apk")),
        )
        createUpdatesPresenter(updater).testWithLifecycleOwner {
            val initial = consumeItemsUntilPredicate { it.installedSha != null }.last()
            initial.eventSink(UpdatesEvent.Check)
            val checked = consumeItemsUntilPredicate { it.remote != null && !it.isChecking }.last()
            assertThat(checked.isNewer).isFalse()
        }
    }

    @Test
    fun `present - a failed Check surfaces the real error and leaves no remote`() = runTest {
        val updater = FakeAppUpdater(
            checkResult = Result.failure(IllegalStateException("http://192.168.8.175:8899 answered HTTP 404")),
        )
        createUpdatesPresenter(updater).testWithLifecycleOwner {
            val initial = consumeItemsUntilPredicate { it.installedSha != null }.last()
            initial.eventSink(UpdatesEvent.Check)
            val failed = consumeItemsUntilPredicate { it.error != null && !it.isChecking }.last()
            assertThat(failed.remote).isNull()
            assertThat(failed.error).contains("answered HTTP 404")
        }
    }

    @Test
    fun `present - a failed download is refused and reported`() = runTest {
        val updater = FakeAppUpdater(
            downloadResult = Result.failure(IllegalStateException("the download does not match the host's sha256 (got deadbeef)")),
        )
        createUpdatesPresenter(updater).testWithLifecycleOwner {
            val initial = consumeItemsUntilPredicate { it.installedSha != null }.last()
            initial.eventSink(UpdatesEvent.Check)
            val checked = consumeItemsUntilPredicate { it.remote != null && !it.isChecking }.last()
            checked.eventSink(UpdatesEvent.Download)
            val failed = consumeItemsUntilPredicate { it.error != null && !it.isDownloading }.last()
            assertThat(failed.downloadedPath).isNull()
            assertThat(failed.error).contains("does not match the host's sha256")
        }
    }

    @Test
    fun `present - Install opens settings instead of installing when the app may not install packages`() = runTest {
        val updater = FakeAppUpdater(canInstall = false)
        createUpdatesPresenter(updater).testWithLifecycleOwner {
            val initial = consumeItemsUntilPredicate { it.installedSha != null }.last()
            initial.eventSink(UpdatesEvent.Check)
            val checked = consumeItemsUntilPredicate { it.remote != null && !it.isChecking }.last()
            checked.eventSink(UpdatesEvent.Download)
            val downloaded = consumeItemsUntilPredicate { it.downloadedPath != null && !it.isDownloading }.last()
            downloaded.eventSink(UpdatesEvent.Install)
            assertThat(updater.installCount).isEqualTo(0)
            assertThat(updater.settingsOpened).isEqualTo(1)
        }
    }

    @Test
    fun `present - Install hands the verified file to the installer when allowed`() = runTest {
        val updater = FakeAppUpdater(canInstall = true)
        createUpdatesPresenter(updater).testWithLifecycleOwner {
            val initial = consumeItemsUntilPredicate { it.installedSha != null }.last()
            initial.eventSink(UpdatesEvent.Check)
            val checked = consumeItemsUntilPredicate { it.remote != null && !it.isChecking }.last()
            checked.eventSink(UpdatesEvent.Download)
            val downloaded = consumeItemsUntilPredicate { it.downloadedPath != null && !it.isDownloading }.last()
            downloaded.eventSink(UpdatesEvent.Install)
            assertThat(updater.installCount).isEqualTo(1)
            assertThat(updater.settingsOpened).isEqualTo(0)
        }
    }

    private fun createUpdatesPresenter(updater: AppUpdater) = UpdatesPresenter(updater = updater)
}

private class FakeAppUpdater(
    var installedInfo: Updater.Installed? = Updater.Installed("aaaa1111aaaa", 100, "/base.apk"),
    var checkResult: Result<Updater.Remote> = Result.success(
        Updater.Remote("bbbb2222bbbb", 200L * 1024 * 1024, "abc1234", "/elementx.apk"),
    ),
    var downloadResult: Result<File> = Result.success(File("/data/app/elementx-bbbb2222bbbb.apk")),
    var canInstall: Boolean = true,
) : AppUpdater {
    var installCount = 0
    var settingsOpened = 0

    override fun installed(): Updater.Installed? = installedInfo
    override suspend fun check(host: String): Updater.Remote = checkResult.getOrThrow()
    override suspend fun download(host: String, remote: Updater.Remote): File = downloadResult.getOrThrow()
    override fun canInstall(): Boolean = canInstall
    override fun openInstallSettings() { settingsOpened++ }
    override fun install(apk: File) { installCount++ }
}
