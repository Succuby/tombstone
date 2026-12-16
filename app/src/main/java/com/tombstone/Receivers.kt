package com.tombstone

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val s = Store(ctx)
        when (intent.action) {
            Scheduler.ACTION_DEADLINE -> if (s.armed) TriggerService.fire(ctx)
            Scheduler.ACTION_WARN -> if (s.armed && !s.warned) {
                s.warned = true
                Notifier.warn(ctx, s.deadline)
                s.log("1-hour warning shown")
            }
            Scheduler.ACTION_CHECK -> {
                val pending = goAsync()
                receiverScope.launch {
                    try {
                        Checks.run(ctx)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}

/** Runs on every restart (also before unlock), app update and clock change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val s = Store(ctx)
        when {
            s.armed && System.currentTimeMillis() >= s.deadline -> {
                s.log("Deadline passed while the phone was off")
                TriggerService.fire(ctx)
            }
            s.armed -> Scheduler.schedule(ctx)
            s.triggered && (s.pendingSms.isNotEmpty() || s.pendingEmail) -> TriggerService.fire(ctx)
        }
    }
}

/** "I'm alive" button on the warning notification. */
class ResetReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (Store(ctx).armed) {
            Scheduler.reset(ctx)
            Notifier.cancelWarning(ctx)
        }
    }
}

/** Delivery result for the last part of each SMS. */
class SmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val number = intent.getStringExtra("number") ?: return
        val s = Store(ctx)
        if (resultCode == Activity.RESULT_OK) {
            s.removePendingSms(number)
            s.log("SMS sent to $number")
        } else {
            s.log("SMS to $number failed (code $resultCode), will retry")
        }
    }
}
