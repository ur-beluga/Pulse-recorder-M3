package com.pulse.recorder.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pulse.recorder.R
import com.pulse.recorder.model.AppUpdateInfo
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

sealed class UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult()
    data class Failed(val reason: String) : UpdateCheckResult()
}

object AppUpdateChecker {
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/ur-beluga/Pulse-recorder-M3/releases/latest"
    private const val RELEASES_FALLBACK_URL =
        "https://github.com/ur-beluga/Pulse-recorder-M3/releases/latest"

    const val UPDATE_CHANNEL_ID = "pulse_app_updates"
    private const val UPDATE_NOTIF_ID = 2001

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                UPDATE_CHANNEL_ID,
                context.getString(R.string.update_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.update_channel_desc)
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun installedVersionName(context: Context): String {
        return try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName?.trim().orEmpty().ifEmpty { "1.0.0" }
        } catch (_: Throwable) {
            "1.0.0"
        }
    }

    fun checkLatestRelease(context: Context): UpdateCheckResult {
        val currentVersion = installedVersionName(context)
        var conn: HttpURLConnection? = null
        return try {
            conn = (URI(LATEST_RELEASE_API).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PulseRecorder-Android/$currentVersion")
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                return UpdateCheckResult.Failed("GitHub returned HTTP $code")
            }

            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(raw)
            val tag = json.optString("tag_name", "").trim()
            if (tag.isEmpty()) {
                return UpdateCheckResult.UpToDate(currentVersion)
            }

            val latestClean = cleanVersion(tag)
            if (!isNewerVersion(latestClean, currentVersion)) {
                return UpdateCheckResult.UpToDate(currentVersion)
            }

            val htmlUrl = json.optString("html_url", RELEASES_FALLBACK_URL)
                .ifBlank { RELEASES_FALLBACK_URL }
            val releaseName = json.optString("name", "Pulse $tag")
                .ifBlank { "Pulse $tag" }
            val releaseNotes = json.optString("body", "").trim()

            var apkUrl: String? = null
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    val url = asset.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                        apkUrl = url
                        break
                    }
                }
            }

            UpdateCheckResult.UpdateAvailable(
                AppUpdateInfo(
                    latestTag = tag,
                    latestVersion = latestClean,
                    currentVersion = currentVersion,
                    releaseName = releaseName,
                    releaseNotes = releaseNotes,
                    releasePageUrl = htmlUrl,
                    apkDownloadUrl = apkUrl
                )
            )
        } catch (t: Throwable) {
            UpdateCheckResult.Failed(t.message ?: "Unable to check for updates")
        } finally {
            conn?.disconnect()
        }
    }

    fun postUpdateNotification(
        context: Context,
        info: AppUpdateInfo,
        accentColor: Int
    ): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        createChannel(context)

        val primaryUrl = info.apkDownloadUrl ?: info.releasePageUrl
        val downloadIntent = Intent(Intent.ACTION_VIEW, Uri.parse(primaryUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val downloadPi = PendingIntent.getActivity(
            context,
            201,
            downloadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_update)
            .setColor(accentColor)
            .setContentTitle("Pulse ${info.latestTag} is available")
            .setContentText("You have v${info.currentVersion} · Tap to download the new update")
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(downloadPi)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(R.drawable.ic_notif_update, "Download", downloadPi)

        if (info.apkDownloadUrl != null && info.releasePageUrl != info.apkDownloadUrl) {
            val notesIntent = Intent(Intent.ACTION_VIEW, Uri.parse(info.releasePageUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val notesPi = PendingIntent.getActivity(
                context,
                202,
                notesIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Release notes", notesPi)
        }

        return try {
            NotificationManagerCompat.from(context).notify(UPDATE_NOTIF_ID, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun cleanVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
    }

    fun isNewerVersion(latest: String, current: String): Boolean {
        val latestParts = parseNumericParts(latest)
        val currentParts = parseNumericParts(current)
        val maxLen = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    private fun parseNumericParts(version: String): List<Int> {
        val cleaned = cleanVersion(version)
        if (cleaned.isEmpty()) return listOf(0)
        return cleaned.split('.').map { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
    }
}
