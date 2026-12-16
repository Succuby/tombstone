package com.tombstone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Notifier {
    private const val CH_WARN = "warn"
    private const val CH_SERVICE = "service"
    private const val CH_STATUS = "status"
    const val SERVICE_ID = 1
    private const val WARN_ID = 2
    private const val STATUS_ID = 3

    private const val GREEN = 0xFF3DFF74.toInt()

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_WARN, "Deadline warnings", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Shown 1 hour before Tombstone sends your messages"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 1200)
            }
        )
        nm.createNotificationChannel(NotificationChannel(CH_SERVICE, "Sending", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_STATUS, "Status and problems", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun open(ctx: Context) = PendingIntent.getActivity(
        ctx, 1, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun warn(ctx: Context, deadline: Long) {
        val at = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(deadline))
        val reset = PendingIntent.getBroadcast(
            ctx, 2, Intent(ctx, ResetReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val action = NotificationCompat.Action.Builder(0, "I'm alive", reset)
            .setAuthenticationRequired(true) // must unlock the phone first
            .build()
        val n = NotificationCompat.Builder(ctx, CH_WARN)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setColor(GREEN)
            .setContentTitle("Tombstone fires at $at")
            .setContentText("Less than 1 hour left. Prove you're alive or your messages go out.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(open(ctx))
            .addAction(action)
            .setOngoing(true)
            .build()
        post(ctx, WARN_ID, n)
    }

    fun cancelWarning(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).cancel(WARN_ID)

    fun sending(ctx: Context): Notification = NotificationCompat.Builder(ctx, CH_SERVICE)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setColor(GREEN)
        .setContentTitle("Dead men tell all tales")
        .setContentText("Sending your messages…")
        .setContentIntent(open(ctx))
        .setOngoing(true)
        .build()

    fun done(ctx: Context, ok: Boolean) = post(
        ctx, STATUS_ID,
        NotificationCompat.Builder(ctx, CH_STATUS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (ok) "Messages sent" else "Some messages couldn't be sent")
            .setContentText("Open Tombstone to see the activity log.")
            .setContentIntent(open(ctx))
            .setAutoCancel(true)
            .build()
    )

    fun problem(ctx: Context, title: String, text: String) = post(
        ctx, STATUS_ID,
        NotificationCompat.Builder(ctx, CH_STATUS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open(ctx))
            .setAutoCancel(true)
            .build()
    )

    private fun post(ctx: Context, id: Int, n: Notification) {
        try {
            ctx.getSystemService(NotificationManager::class.java).notify(id, n)
        } catch (e: SecurityException) {
            // Notifications not allowed; the switch still works.
        }
    }
}
