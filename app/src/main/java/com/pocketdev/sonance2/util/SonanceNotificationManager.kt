package com.pocketdev.sonance2.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pocketdev.sonance2.MainActivity
import com.pocketdev.sonance2.R
import java.util.concurrent.ConcurrentHashMap

/**
 * Native Android notification manager for AI playlist completion/failure,
 * playlist imports, and offline downloads. Deduplicates notifications by operation ID
 * and routes taps directly to the relevant playlist/screen even on cold start.
 */
object SonanceNotificationManager {

    const val CHANNEL_AI_PLAYLISTS = "sonance_ai_playlists"
    const val CHANNEL_IMPORTS = "sonance_imports"
    const val CHANNEL_DOWNLOADS = "sonance_downloads"

    const val EXTRA_NAV_ROUTE = "sonance_nav_route"
    const val EXTRA_PLAYLIST_ID = "sonance_playlist_id"

    private val sentKeys = ConcurrentHashMap.newKeySet<String>()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val aiChannel = NotificationChannel(
            CHANNEL_AI_PLAYLISTS,
            "AI Playlists",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifications when AI-generated playlists finish processing"
        }

        val importChannel = NotificationChannel(
            CHANNEL_IMPORTS,
            "Playlist Imports",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifications when Spotify or YouTube playlist imports finish"
        }

        val downloadChannel = NotificationChannel(
            CHANNEL_DOWNLOADS,
            "Offline Downloads",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Notifications for completed or failed offline audio downloads"
        }

        manager.createNotificationChannels(listOf(aiChannel, importChannel, downloadChannel))
    }

    fun canPostNotifications(context: Context): Boolean {
        if (!com.pocketdev.sonance2.data.SettingsRepository.settings.value.notificationsEnabled) {
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun notifyAiPlaylistReady(
        context: Context,
        generationId: String,
        playlistTitle: String,
        trackCount: Int,
        savedPlaylistId: String? = null
    ) {
        val dedupeKey = "ai_ready_$generationId"
        if (!sentKeys.add(dedupeKey)) return
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val route = if (!savedPlaylistId.isNullOrBlank()) "library" else "ai_mix"
        val pendingIntent = buildTapIntent(
            context = context,
            requestCode = dedupeKey.hashCode(),
            route = route,
            playlistId = savedPlaylistId
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_AI_PLAYLISTS)
            .setSmallIcon(R.drawable.logo)
            .setContentTitle("Your playlist is ready!")
            .setContentText("Your \"$playlistTitle\" playlist ($trackCount tracks) has been generated. Tap to explore.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Your \"$playlistTitle\" playlist ($trackCount verified tracks) has been generated. Tap to explore."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        postSafely(context, dedupeKey.hashCode(), notification)
    }

    fun notifyAiPlaylistFailed(
        context: Context,
        generationId: String,
        reason: String
    ) {
        val dedupeKey = "ai_failed_$generationId"
        if (!sentKeys.add(dedupeKey)) return
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val pendingIntent = buildTapIntent(
            context = context,
            requestCode = dedupeKey.hashCode(),
            route = "ai_mix",
            playlistId = null
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_AI_PLAYLISTS)
            .setSmallIcon(R.drawable.logo)
            .setContentTitle("AI playlist generation could not finish")
            .setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        postSafely(context, dedupeKey.hashCode(), notification)
    }

    fun notifyImportCompleted(
        context: Context,
        importId: String,
        playlistName: String,
        matchedCount: Int,
        savedPlaylistId: String
    ) {
        val dedupeKey = "import_ok_$importId"
        if (!sentKeys.add(dedupeKey)) return
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val pendingIntent = buildTapIntent(
            context = context,
            requestCode = dedupeKey.hashCode(),
            route = "library",
            playlistId = savedPlaylistId
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_IMPORTS)
            .setSmallIcon(R.drawable.logo)
            .setContentTitle("Playlist imported")
            .setContentText("\"$playlistName\" imported with $matchedCount tracks. Tap to open.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        postSafely(context, dedupeKey.hashCode(), notification)
    }

    fun notifyDownloadCompleted(
        context: Context,
        downloadKey: String,
        title: String,
        detail: String
    ) {
        val dedupeKey = "dl_ok_$downloadKey"
        if (!sentKeys.add(dedupeKey)) return
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val pendingIntent = buildTapIntent(
            context = context,
            requestCode = dedupeKey.hashCode(),
            route = "offline_library",
            playlistId = null
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.logo)
            .setContentTitle(title)
            .setContentText(detail)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        postSafely(context, dedupeKey.hashCode(), notification)
    }

    private fun buildTapIntent(
        context: Context,
        requestCode: Int,
        route: String,
        playlistId: String?
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_ROUTE, route)
            if (!playlistId.isNullOrBlank()) {
                putExtra(EXTRA_PLAYLIST_ID, playlistId)
            }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun postSafely(context: Context, id: Int, notification: android.app.Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently
        }
    }
}
