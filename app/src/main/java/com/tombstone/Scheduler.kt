package com.tombstone

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * The deadline is a fixed wall-clock time, armed with setAlarmClock (fires exactly, even in Doze).
 * The 1-hour warning is an exact alarm. Background checks (GPS fix, Gmail login test) are inexact
 * and spaced out to save battery:
 *   more than 24h left  -> once a day
 *   3h to 24h left      -> once an hour
 *   last 3h             -> every 15 minutes
 */
object Scheduler {
    const val ACTION_DEADLINE = "com.tombstone.DEADLINE"
    const val ACTION_WARN = "com.tombstone.WARN"
    const val ACTION_CHECK = "com.tombstone.CHECK"

    const val MINUTE = 60_000L
    const val HOUR = 60 * MINUTE
    const val DAY = 24 * HOUR
    const val WARN_BEFORE = HOUR

    fun arm(ctx: Context, durationMs: Long) {
        val s = Store(ctx)
        s.durationMs = durationMs
        s.triggered = false
        s.warned = false
        s.pendingSms = emptyList()
        s.pendingEmail = false
        s.deadline = System.currentTimeMillis() + durationMs
        Notifier.cancelWarning(ctx)
        schedule(ctx)
    }

    /** Proof of life: restart the countdown with the same length. */
    fun reset(ctx: Context) {
        val s = Store(ctx)
        if (s.durationMs <= 0L) return
        arm(ctx, s.durationMs)
        s.log("Reset. Next deadline in ${formatSpan(s.durationMs)}")
    }

    fun disarm(ctx: Context) {
        val s = Store(ctx)
        s.deadline = 0L
        s.triggered = false
        s.warned = false
        cancelAll(ctx)
        Notifier.cancelWarning(ctx)
        s.log("Switch disarmed")
    }

    /** Re-asserts every alarm from the stored deadline. Safe to call any number of times. */
    fun schedule(ctx: Context) {
        val s = Store(ctx)
        if (!s.armed) {
            cancelAll(ctx)
            return
        }
        val am = ctx.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()

        val show = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        am.setAlarmClock(AlarmManager.AlarmClockInfo(s.deadline, show), pi(ctx, ACTION_DEADLINE))

        val warnAt = s.deadline - WARN_BEFORE
        if (!s.warned && warnAt > now) exact(am, warnAt, pi(ctx, ACTION_WARN)) else am.cancel(pi(ctx, ACTION_WARN))

        val next = nextCheckAt(now, s.deadline)
        if (next != null) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi(ctx, ACTION_CHECK))
            s.nextCheckAt = next
        } else {
            am.cancel(pi(ctx, ACTION_CHECK))
            s.nextCheckAt = 0L
        }
    }

    fun nextCheckAt(now: Long, deadline: Long): Long? {
        val left = deadline - now
        if (left <= 0) return null
        val next = when {
            left > DAY -> minOf(now + DAY, deadline - DAY)
            left > 3 * HOUR -> minOf(now + HOUR, deadline - 3 * HOUR)
            else -> now + 15 * MINUTE
        }.coerceAtLeast(now + MINUTE)
        return if (next < deadline) next else null
    }

    private fun exact(am: AlarmManager, at: Long, pi: PendingIntent) {
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun cancelAll(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        listOf(ACTION_DEADLINE, ACTION_WARN, ACTION_CHECK).forEach { am.cancel(pi(ctx, it)) }
        Store(ctx).nextCheckAt = 0L
    }

    private fun pi(ctx: Context, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, action.hashCode(),
            Intent(ctx, AlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    fun formatSpan(ms: Long): String {
        var m = ms / MINUTE
        val mo = m / (30 * 1440); m -= mo * 30 * 1440
        val wk = m / (7 * 1440); m -= wk * 7 * 1440
        val d = m / 1440; m -= d * 1440
        val h = m / 60; m -= h * 60
        val parts = listOfNotNull(
            if (mo > 0) "${mo}mo" else null, if (wk > 0) "${wk}w" else null, if (d > 0) "${d}d" else null,
            if (h > 0) "${h}h" else null, if (m > 0) "${m}m" else null
        )
        return if (parts.isEmpty()) "0m" else parts.joinToString(" ")
    }
}
