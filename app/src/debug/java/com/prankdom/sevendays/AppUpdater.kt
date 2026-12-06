package com.prankdom.sevendays

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlin.concurrent.thread

private const val REPOSITORY = "LuckyNate/SevenDays"
private const val FEED = "https://api.github.com/repos/$REPOSITORY/releases/latest"
private const val ASSET = "SevenDays.apk"
private const val CHECK_INTERVAL = 5 * 60 * 1000L

internal data class UpdateRelease(val version: Long, val url: String, val size: Long, val digest: String?)

internal fun readUpdate(json: JSONObject, installed: Long): UpdateRelease? {
    if (json.optBoolean("draft") || json.optBoolean("prerelease")) return null
    val tag = json.optString("tag_name")
    val version = Regex("build-([1-9][0-9]*)").matchEntire(tag)
        ?.groupValues?.get(1)?.toLongOrNull() ?: return null
    if (version <= installed) return null

    val assets = json.optJSONArray("assets") ?: return null
    for (i in 0 until assets.length()) {
        val asset = assets.optJSONObject(i) ?: continue
        if (asset.optString("name") != ASSET || asset.optString("state") != "uploaded") continue
        val url = "https://github.com/$REPOSITORY/releases/download/$tag/$ASSET"
        val size = asset.optLong("size")
        if (asset.optString("browser_download_url") != url || size <= 0) continue
        val digest = asset.optString("digest").takeUnless { it.isEmpty() || it == "null" }
        if (digest != null && !Regex("sha256:[0-9a-fA-F]{64}").matches(digest)) continue
        return UpdateRelease(version, url, size, digest)
    }
    return null
}

internal class AppUpdater(private val activity: Activity) {
    private val main = Handler(Looper.getMainLooper())
    private val packageName = activity.packageName
    private val installedVersion by lazy {
        activity.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0)).longVersionCode
    }
    private var resumed = false
    private var checking = false
    private var downloading = false
    private var offeredVersion = 0L
    private var pendingApk: File? = null
    private val ticker = object : Runnable {
        override fun run() {
            if (!resumed) return
            check()
            main.postDelayed(this, CHECK_INTERVAL)
        }
    }

    fun resume() {
        resumed = true
        pendingApk?.let {
            pendingApk = null
            openInstaller(it)
        }
        main.removeCallbacks(ticker)
        main.post(ticker)
    }

    fun pause() {
        resumed = false
        main.removeCallbacks(ticker)
    }

    private fun canShowUi() = resumed && !activity.isFinishing && !activity.isDestroyed

    private fun check() {
        if (checking || downloading) return
        checking = true
        thread(name = "SevenDaysUpdateCheck") {
            val update = try {
                val connection = connect(FEED, 10_000)
                try {
                    connection.setRequestProperty("Accept", "application/vnd.github+json")
                    val json = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    readUpdate(JSONObject(json), installedVersion)
                } finally {
                    connection.disconnect()
                }
            } catch (e: Exception) {
                Log.d("SevenDaysUpdater", "No update available", e)
                null
            }
            main.post {
                checking = false
                if (update != null && canShowUi() && !downloading && update.version > offeredVersion) {
                    offeredVersion = update.version
                    AlertDialog.Builder(activity)
                        .setTitle("SevenDays update")
                        .setMessage("Version 0.1.${update.version} is available. Download and install?")
                        .setNegativeButton("Later", null)
                        .setPositiveButton("Update") { _, _ -> download(update) }
                        .show()
                }
            }
        }
    }

    private fun download(update: UpdateRelease) {
        if (downloading) return
        downloading = true
        thread(name = "SevenDaysUpdateDownload") {
            val folder = File(activity.cacheDir, "updates")
            val temp = File(folder, "SevenDays-part.apk")
            val apk = File(folder, ASSET)
            try {
                if (!folder.isDirectory && !folder.mkdirs()) throw IOException("No download folder")
                val sha = MessageDigest.getInstance("SHA-256")
                val connection = connect(update.url, 30_000)
                try {
                    DigestInputStream(connection.inputStream, sha).use { input ->
                        temp.outputStream().use { output ->
                            val buffer = ByteArray(8192)
                            var written = 0L
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                written += count
                                if (written > update.size) throw IOException("Unexpected download size")
                                output.write(buffer, 0, count)
                            }
                            if (written != update.size) throw IOException("Incomplete download")
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                if (update.digest != null) {
                    val actual = "sha256:" + sha.digest().joinToString("") { "%02x".format(it) }
                    if (!actual.equals(update.digest, ignoreCase = true)) throw IOException("Download checksum mismatch")
                }
                // Android checks signing compatibility again before replacing the installed app.
                val info = activity.packageManager.getPackageArchiveInfo(
                    temp.absolutePath, PackageManager.PackageInfoFlags.of(0)
                )
                if (info?.packageName != packageName || info.longVersionCode != update.version) {
                    throw IOException("Unexpected APK package or version")
                }
                if (!temp.renameTo(apk)) throw IOException("Could not save the APK")
                main.post {
                    downloading = false
                    if (canShowUi()) openInstaller(apk) else pendingApk = apk
                }
            } catch (e: Exception) {
                temp.delete()
                Log.w("SevenDaysUpdater", "Update download failed", e)
                main.post {
                    downloading = false
                    offeredVersion = 0L
                    if (canShowUi()) showError("Couldn’t download the SevenDays update.")
                }
            }
        }
    }

    private fun openInstaller(apk: File) {
        try {
            val uri = FileProvider.getUriForFile(activity, "$packageName.updates", apk)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(intent)
        } catch (e: Exception) {
            offeredVersion = 0L
            Log.w("SevenDaysUpdater", "Could not open the installer", e)
            if (canShowUi()) showError("Couldn’t open Android’s installer.")
        }
    }

    private fun showError(message: String) {
        AlertDialog.Builder(activity).setMessage(message).setPositiveButton("OK", null).show()
    }

    private fun connect(url: String, readTimeoutMs: Int) =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
        }
}
