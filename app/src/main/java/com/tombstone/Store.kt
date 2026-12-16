package com.tombstone

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SmsContact(val name: String, val number: String)

/**
 * All settings and switch state. Kept in device-protected storage so the switch can re-arm and
 * fire after a reboot before the phone is unlocked (direct boot). Only the Gmail app password is
 * encrypted, with a key held in the Android Keystore.
 */
class Store(context: Context) {
    private val ctx = context.applicationContext
    private val p: SharedPreferences =
        ctx.createDeviceProtectedStorageContext().getSharedPreferences("tombstone", Context.MODE_PRIVATE)

    // Switch state
    var durationMs: Long
        get() = p.getLong("duration", 0L)
        set(v) = p.edit().putLong("duration", v).apply()
    var deadline: Long
        get() = p.getLong("deadline", 0L)
        set(v) = p.edit().putLong("deadline", v).commit().let { }
    var triggered: Boolean
        get() = p.getBoolean("triggered", false)
        set(v) = p.edit().putBoolean("triggered", v).commit().let { }
    var triggeredAt: Long
        get() = p.getLong("triggeredAt", 0L)
        set(v) = p.edit().putLong("triggeredAt", v).apply()
    var warned: Boolean
        get() = p.getBoolean("warned", false)
        set(v) = p.edit().putBoolean("warned", v).apply()
    var nextCheckAt: Long
        get() = p.getLong("nextCheck", 0L)
        set(v) = p.edit().putLong("nextCheck", v).apply()
    var lastCheckAt: Long
        get() = p.getLong("lastCheck", 0L)
        set(v) = p.edit().putLong("lastCheck", v).apply()

    val armed: Boolean get() = deadline > 0L && !triggered

    // Message
    var message: String
        get() = p.getString("message", null) ?: DEFAULT_MESSAGE
        set(v) = p.edit().putString("message", v).apply()
    var oneDrive: String
        get() = p.getString("onedrive", "") ?: ""
        set(v) = p.edit().putString("onedrive", v).apply()
    var includeGps: Boolean
        get() = p.getBoolean("gps", true)
        set(v) = p.edit().putBoolean("gps", v).apply()
    var myPhone: String
        get() = p.getString("myPhone", "") ?: ""
        set(v) = p.edit().putString("myPhone", v).apply()

    // Recipients
    var smsContacts: List<SmsContact>
        get() {
            val arr = JSONArray(p.getString("sms", "[]"))
            return (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                SmsContact(o.getString("name"), o.getString("number"))
            }
        }
        set(v) {
            val arr = JSONArray()
            v.forEach { arr.put(JSONObject().put("name", it.name).put("number", it.number)) }
            p.edit().putString("sms", arr.toString()).apply()
        }
    var emails: List<String>
        get() = JSONArray(p.getString("emails", "[]")).let { a -> (0 until a.length()).map { a.getString(it) } }
        set(v) = p.edit().putString("emails", JSONArray(v).toString()).apply()

    // Gmail
    var gmail: String
        get() = p.getString("gmail", "") ?: ""
        set(v) = p.edit().putString("gmail", v).apply()
    var gmailPassEnc: String
        get() = p.getString("gmailPass", "") ?: ""
        set(v) = p.edit().putString("gmailPass", v).apply()
    var gmailOk: Boolean
        get() = p.getBoolean("gmailOk", false)
        set(v) = p.edit().putBoolean("gmailOk", v).apply()
    var gmailCheckedAt: Long
        get() = p.getLong("gmailChecked", 0L)
        set(v) = p.edit().putLong("gmailChecked", v).apply()

    // Last known location
    var lat: Double
        get() = java.lang.Double.longBitsToDouble(p.getLong("lat", 0L))
        set(v) = p.edit().putLong("lat", java.lang.Double.doubleToRawLongBits(v)).apply()
    var lon: Double
        get() = java.lang.Double.longBitsToDouble(p.getLong("lon", 0L))
        set(v) = p.edit().putLong("lon", java.lang.Double.doubleToRawLongBits(v)).apply()
    var accuracy: Float
        get() = p.getFloat("acc", 0f)
        set(v) = p.edit().putFloat("acc", v).apply()
    var fixAt: Long
        get() = p.getLong("fixAt", 0L)
        set(v) = p.edit().putLong("fixAt", v).apply()

    // Delivery after the switch fires
    var outText: String
        get() = p.getString("outText", "") ?: ""
        set(v) = p.edit().putString("outText", v).commit().let { }
    var pendingSms: List<String>
        get() = JSONArray(p.getString("pendingSms", "[]")).let { a -> (0 until a.length()).map { a.getString(it) } }
        set(v) = p.edit().putString("pendingSms", JSONArray(v).toString()).commit().let { }
    var pendingEmail: Boolean
        get() = p.getBoolean("pendingEmail", false)
        set(v) = p.edit().putBoolean("pendingEmail", v).commit().let { }

    @Synchronized
    fun removePendingSms(number: String) {
        pendingSms = pendingSms.filter { it != number }
    }

    // Activity log, newest first
    val log: List<String>
        get() = JSONArray(p.getString("log", "[]")).let { a -> (0 until a.length()).map { a.getString(it) } }

    @Synchronized
    fun log(entry: String) {
        val stamp = SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date())
        val list = listOf("$stamp  $entry") + log.take(59)
        p.edit().putString("log", JSONArray(list).toString()).apply()
    }

    fun registerListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = p.registerOnSharedPreferenceChangeListener(l)
    fun unregisterListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = p.unregisterOnSharedPreferenceChangeListener(l)

    companion object {
        const val DEFAULT_MESSAGE =
            "If you're getting this, I haven't checked in with Tombstone and may be in trouble. " +
                "Please try to reach me. My last known location and important files are below."
    }
}
