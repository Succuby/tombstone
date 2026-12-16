package com.tombstone

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.telephony.SmsManager
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import javax.mail.Message
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

object Locator {
    /** Takes one fix and stores it as the last known location. Returns null without permission or signal. */
    suspend fun fix(ctx: Context, precise: Boolean): Location? {
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) return null
        return try {
            val client = LocationServices.getFusedLocationProviderClient(ctx)
            val priority = if (precise) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY
            val cts = CancellationTokenSource()
            val loc = withTimeoutOrNull(30_000) { client.getCurrentLocation(priority, cts.token).await() }
                ?: run { cts.cancel(); client.lastLocation.await() }
            loc?.also { save(ctx, it) }
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun save(ctx: Context, l: Location) {
        val s = Store(ctx)
        if (l.time < s.fixAt) return
        s.lat = l.latitude
        s.lon = l.longitude
        s.accuracy = l.accuracy
        s.fixAt = l.time
    }
}

object Composer {
    fun text(s: Store, test: Boolean = false): String = buildString {
        if (test) append("[TEST - you're fine, this is only a test]\n\n")
        append(s.message.trim())
        if (s.includeGps) {
            if (s.fixAt > 0) {
                val time = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(s.fixAt))
                append("\n\nLast known location ($time, within ${s.accuracy.toInt()} m):\n")
                append("https://maps.google.com/?q=%.6f,%.6f".format(Locale.US, s.lat, s.lon))
            } else {
                append("\n\nLast known location: not available.")
            }
        }
        if (s.oneDrive.isNotBlank()) append("\n\nMy files: ${s.oneDrive.trim()}")
        append("\n\nSent automatically by Tombstone.")
    }

    fun subject(s: Store, test: Boolean = false) =
        (if (test) "[TEST] " else "") + "Tombstone: a message from ${s.gmail.substringBefore('@')}"
}

object Sms {
    fun send(ctx: Context, number: String, text: String) {
        if (ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            Store(ctx).log("No SMS permission: couldn't text $number")
            return
        }
        var sms = ctx.getSystemService(SmsManager::class.java)
        val subId = SmsManager.getDefaultSmsSubscriptionId()
        if (subId != -1) sms = sms.createForSubscriptionId(subId)
        val parts = sms.divideMessage(text)
        val sent = PendingIntent.getBroadcast(
            ctx, number.hashCode(),
            Intent(ctx, SmsSentReceiver::class.java).putExtra("number", number),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // Only the last part reports back; it is sent once the earlier parts have gone.
        val intents = ArrayList<PendingIntent?>(parts.size).apply {
            repeat(parts.size - 1) { add(null) }
            add(sent)
        }
        try {
            sms.sendMultipartTextMessage(number, null, parts, intents, null)
        } catch (e: Exception) {
            Store(ctx).log("SMS to $number failed: ${e.message}")
        }
    }
}

object Mailer {
    private fun session(user: String, pass: String): Session {
        val props = Properties().apply {
            put("mail.smtp.host", "smtp.gmail.com")
            put("mail.smtp.port", "465")
            put("mail.smtp.auth", "true")
            put("mail.smtp.ssl.enable", "true")
            put("mail.smtp.connectiontimeout", "20000")
            put("mail.smtp.timeout", "20000")
            put("mail.smtp.writetimeout", "20000")
        }
        return Session.getInstance(props, object : javax.mail.Authenticator() {
            override fun getPasswordAuthentication() = javax.mail.PasswordAuthentication(user, pass)
        })
    }

    /** Logs in and out without sending anything. Throws with the reason on failure. */
    fun check(user: String, pass: String) {
        session(user, pass).getTransport("smtp").use { it.connect("smtp.gmail.com", user, pass) }
    }

    fun send(user: String, pass: String, to: List<String>, subject: String, body: String) {
        val msg = MimeMessage(session(user, pass)).apply {
            setFrom(InternetAddress(user, "Tombstone"))
            setRecipients(Message.RecipientType.TO, to.map { InternetAddress(it) }.toTypedArray())
            setSubject(subject, "UTF-8")
            setText(body, "UTF-8")
        }
        javax.mail.Transport.send(msg)
    }
}

/** The background check: refresh GPS, test the Gmail login daily, raise the warning if due, re-arm. */
object Checks {
    suspend fun run(ctx: Context) {
        val s = Store(ctx)
        val now = System.currentTimeMillis()
        if (!s.armed) return
        if (now >= s.deadline) {
            TriggerService.fire(ctx)
            return
        }
        s.lastCheckAt = now
        if (s.includeGps) Locator.fix(ctx, precise = false)

        if (now - s.gmailCheckedAt > 23 * Scheduler.HOUR && s.gmail.isNotBlank()) {
            val pass = Crypto.decrypt(s.gmailPassEnc)
            if (pass != null) {
                try {
                    Mailer.check(s.gmail, pass)
                    s.gmailOk = true
                } catch (e: Exception) {
                    s.gmailOk = false
                    Notifier.problem(ctx, "Gmail login failed", "Tombstone can't send email. Open Settings and reconnect Gmail.")
                    s.log("Daily Gmail check failed: ${e.message}")
                }
                s.gmailCheckedAt = now
            }
        }

        if (!s.warned && s.deadline - now <= Scheduler.WARN_BEFORE) {
            s.warned = true
            Notifier.warn(ctx, s.deadline)
        }
        Scheduler.schedule(ctx)
    }
}
