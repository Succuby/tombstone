package com.tombstone

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs when the timer hits zero: takes a last GPS fix, writes the message once, then keeps
 * retrying SMS and email (no signal, no internet, phone still locked) for up to a day.
 */
class TriggerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(
            Notifier.SERVICE_ID, Notifier.sending(this),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
        if (job?.isActive != true) {
            wake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tombstone:trigger")
                .apply { acquire(25 * Scheduler.HOUR) }
            job = scope.launch {
                try {
                    deliver()
                } finally {
                    wake?.let { if (it.isHeld) it.release() }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    private suspend fun deliver() {
        val s = Store(this)
        if (!s.triggered) {
            s.triggered = true
            s.triggeredAt = System.currentTimeMillis()
            s.log("Timer hit zero. Dead men tell all tales.")
            Notifier.cancelWarning(this)
            if (s.includeGps) Locator.fix(this, precise = true)
            s.outText = Composer.text(s)
            s.pendingSms = s.smsContacts.map { it.number }.distinct()
            s.pendingEmail = s.emails.isNotEmpty()
        }

        val giveUpAt = s.triggeredAt + 24 * Scheduler.HOUR
        var wait = Scheduler.MINUTE
        while (System.currentTimeMillis() < giveUpAt) {
            s.pendingSms.forEach { Sms.send(this, it, s.outText) }
            if (s.pendingEmail) sendEmail(s)
            delay(20_000) // let SMS delivery reports arrive
            if (s.pendingSms.isEmpty() && !s.pendingEmail) break
            delay(wait)
            wait = (wait * 2).coerceAtMost(30 * Scheduler.MINUTE)
        }

        val failed = s.pendingSms.size + if (s.pendingEmail) 1 else 0
        if (failed == 0) s.log("All messages sent") else s.log("Gave up after 24h; $failed still unsent")
        Notifier.done(this, failed == 0)
    }

    private fun sendEmail(s: Store) {
        val pass = Crypto.decrypt(s.gmailPassEnc)
        if (s.gmail.isBlank() || pass == null) {
            s.log("Email waiting: Gmail not set up or phone not unlocked yet")
            return
        }
        try {
            Mailer.send(s.gmail, pass, s.emails, Composer.subject(s), s.outText)
            s.pendingEmail = false
            s.log("Email sent to ${s.emails.size} recipient(s)")
        } catch (e: Exception) {
            s.log("Email failed: ${e.message}. Will retry")
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun fire(ctx: Context) {
            try {
                ctx.startForegroundService(Intent(ctx, TriggerService::class.java))
            } catch (e: Exception) {
                Store(ctx).log("Couldn't start sending: ${e.message}")
            }
        }
    }
}
