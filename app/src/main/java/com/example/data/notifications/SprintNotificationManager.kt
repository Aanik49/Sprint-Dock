package com.example.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R

object SprintNotificationManager {
    private const val CHANNEL_DEADLINES = "sprintdock_deadlines"
    private const val CHANNEL_UPDATES = "sprintdock_updates"
    private const val CHANNEL_MESSAGES = "sprintdock_messages"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channels = listOf(
                NotificationChannel(
                    CHANNEL_DEADLINES,
                    "Impending Deadlines",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts for upcoming sprint and task deadlines"
                },
                NotificationChannel(
                    CHANNEL_UPDATES,
                    "Task & Sprint Updates",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Real-time notifications when shared sprint tasks update"
                },
                NotificationChannel(
                    CHANNEL_MESSAGES,
                    "Direct Messages",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Instant team direct messages and channel updates"
                }
            )
            channels.forEach { manager.createNotificationChannel(it) }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun postTaskUpdateNotification(
        context: Context,
        title: String,
        body: String,
        notificationId: Int = (System.currentTimeMillis() % 100000).toInt()
    ): Boolean {
        return postNotification(context, CHANNEL_UPDATES, title, body, notificationId)
    }

    fun postDeadlineNotification(
        context: Context,
        title: String,
        body: String,
        notificationId: Int = (System.currentTimeMillis() % 100000).toInt()
    ): Boolean {
        return postNotification(context, CHANNEL_DEADLINES, title, body, notificationId)
    }

    fun postMessageNotification(
        context: Context,
        sender: String,
        body: String,
        notificationId: Int = (System.currentTimeMillis() % 100000).toInt()
    ): Boolean {
        return postNotification(context, CHANNEL_MESSAGES, sender, body, notificationId)
    }

    private fun postNotification(
        context: Context,
        channelId: String,
        title: String,
        body: String,
        notificationId: Int
    ): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun launchEmailDigestComposer(
        context: Context,
        recipientEmail: String,
        subject: String,
        body: String
    ): Boolean {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:")
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipientEmail))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, "Send SprintDock Mail Alert"))
            true
        }.getOrDefault(false)
    }
}
