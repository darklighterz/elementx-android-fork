/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.updates

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.di.annotations.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Updating this app from a machine on the same network, without a cable.
 *
 * The host is a small HTTP server (~/elementx-builds/ota-serve.py) that publishes the APK the build
 * just produced and the sha256 of it. The app fetches the manifest, downloads the APK, hashes the
 * bytes it received, and only then hands the file to the system installer. The hash is the point: a
 * download that is truncated or replaced in transit is refused here, by the same measure used to
 * prove which build the phone is running. Authenticity comes from Android's signature check at
 * install — a foreign-key APK cannot install over this one.
 *
 * Identity is the installed APK's sha256, never a version string: versionCode is derived upstream
 * and does not change between fork builds.
 */
object Updater {

    /** What the host says it is serving. */
    data class Remote(val sha256: String, val bytes: Long, val built: String, val apk: String)

    /** What this phone is running, measured from the installed file rather than from a version string. */
    data class Installed(val sha256: String?, val bytes: Long, val path: String)

    fun installed(context: Context): Installed? = runCatching {
        val apk = File(context.applicationInfo.sourceDir)
        Installed(sha256(apk), apk.length(), apk.absolutePath)
    }.getOrNull()

    fun sha256(file: File): String? = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /**
     * Accepts "1.2.3.4:8899", "http://1.2.3.4:8899/" and "1.2.3.4" — a person types the address, not a URL.
     * Validated here so the message names the field the person typed rather than a Java parser error.
     */
    fun baseUrl(entered: String): String {
        var h = entered.trim().removeSuffix("/")
        if (h.startsWith("http://")) h = h.removePrefix("http://")
        if (h.startsWith("https://")) h = h.removePrefix("https://")
        val host = h.substringBefore('/')
        val port = host.substringAfter(':', "")
        if (host.isEmpty()) throw IllegalStateException("type the host's address, for example 192.168.8.175:8899")
        if (port.isNotEmpty() && port.toIntOrNull() == null) {
            throw IllegalStateException("\"$host\" is not an address with a numeric port — try 192.168.8.175:8899")
        }
        if (!host.substringBefore(':').matches(Regex("""[0-9A-Za-z._\-]+"""))) {
            throw IllegalStateException("\"$host\" does not look like an address — try 192.168.8.175:8899")
        }
        return "http://$host"
    }

    /**
     * Open the connection on the LAN, not on whatever the phone calls its default network.
     * Measured on the Pixel with Wi-Fi and LTE both up: the LAN has no internet, so Android keeps
     * the mobile network as the default and a plain socket leaves over LTE where a private address
     * does not exist. Asking an explicitly chosen Wi-Fi/Ethernet network fixes it.
     */
    fun lan(context: Context, url: String, timeoutMs: Int = 8_000): HttpURLConnection {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val lan = cm?.allNetworks?.firstOrNull { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@firstOrNull false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
        val c = (lan?.openConnection(URL(url)) ?: URL(url).openConnection()) as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.instanceFollowRedirects = true
        return c
    }

    /** Read the host's manifest. Throws with a sentence that says what went wrong and at which address. */
    fun check(context: Context, entered: String): Remote {
        val base = baseUrl(entered)
        val c = lan(context, "$base/manifest.json")
        try {
            if (c.responseCode != 200) throw IllegalStateException("$base answered HTTP ${c.responseCode}")
            val body = c.inputStream.bufferedReader().readText()
            val o = JSONObject(body)
            val sha = o.optString("sha256")
            if (sha.length < 16) throw IllegalStateException("$base/manifest.json has no sha256")
            return Remote(
                sha256 = sha.lowercase(),
                bytes = o.optLong("bytes", 0),
                built = o.optString("built", "?"),
                apk = o.optString("apk", "/elementx.apk"),
            )
        } finally {
            c.disconnect()
        }
    }

    /**
     * Download to a private directory and verify. Returns the file only when its sha256 equals the
     * one the host published — a half-downloaded APK is not an update.
     */
    fun download(context: Context, entered: String, remote: Remote): File {
        val dir = File(context.filesDir, "updates").apply { mkdirs() }
        val out = File(dir, "elementx-${remote.sha256.take(12)}.apk")
        if (out.exists() && sha256(out) == remote.sha256) return out
        val base = baseUrl(entered)
        val c = lan(context, base + remote.apk, timeoutMs = 20_000)
        try {
            if (c.responseCode != 200) throw IllegalStateException("$base${remote.apk} answered HTTP ${c.responseCode}")
            c.inputStream.use { input ->
                out.outputStream().use { output -> input.copyTo(output, 1 shl 16) }
            }
        } finally {
            c.disconnect()
        }
        val got = sha256(out)
        if (got != remote.sha256) {
            out.delete()
            throw IllegalStateException("the download does not match the host's sha256 (got ${got?.take(16) ?: "nothing"})")
        }
        // Old builds are not kept: this directory holds one APK at a time.
        dir.listFiles()?.filter { it != out }?.forEach { it.delete() }
        return out
    }

    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    "package:${context.packageName}".let(Uri::parse),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** Hand the verified file to the system installer. The person still taps Install; Android requires it. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }
}

/** The updater as the presenter sees it, so tests can replace every network and installer step. */
interface AppUpdater {
    fun installed(): Updater.Installed?
    suspend fun check(host: String): Updater.Remote
    suspend fun download(host: String, remote: Updater.Remote): File
    fun canInstall(): Boolean
    fun openInstallSettings()
    fun install(apk: File)
}

@ContributesBinding(AppScope::class)
class DefaultAppUpdater(
    @ApplicationContext private val context: Context,
) : AppUpdater {
    override fun installed(): Updater.Installed? = Updater.installed(context)

    override suspend fun check(host: String): Updater.Remote = withContext(Dispatchers.IO) {
        Updater.check(context, host)
    }

    override suspend fun download(host: String, remote: Updater.Remote): File = withContext(Dispatchers.IO) {
        Updater.download(context, host, remote)
    }

    override fun canInstall(): Boolean = Updater.canInstall(context)

    override fun openInstallSettings() = Updater.openInstallSettings(context)

    override fun install(apk: File) = Updater.install(context, apk)
}
