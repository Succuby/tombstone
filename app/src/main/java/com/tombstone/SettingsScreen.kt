package com.tombstone

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFFE6E8E4)
private val Warn = Color(0xFFFFB34D)
private val Err = Color(0xFFFF7B70)
private val Ok = Color(0xFF7DFFA4)
private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

@Composable
fun SettingsScreen(onBack: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) } // bumps on resume so permission states refresh

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {} // keep touches away from the graveyard underneath
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Mist) }
            Text("Settings", fontFamily = FontFamily.Serif, fontSize = 22.sp, color = Ink)
        }

        GmailSection(store)
        MessageSection(store)
        SmsSection(store)
        EmailSection(store)
        PermissionsSection(ctx, tick)
        TimerSection(store, tick, onChanged)
        TestSection(store)
        LogSection(store, tick)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Section(title: String, trailing: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .background(Color(0xFF0A0B0B), RoundedCornerShape(14.dp))
            .border(1.dp, Color(0xFF1C1F1D), RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontFamily = FontFamily.Serif, fontSize = 17.sp, color = Ink, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun Hint(text: String, color: Color = Mist) = Text(text, fontSize = 12.sp, color = color, modifier = Modifier.padding(top = 4.dp))

@Composable
private fun Pill(text: String, good: Boolean) = Text(
    text, fontSize = 11.sp, color = if (good) Ok else Warn,
    modifier = Modifier
        .background(if (good) Color(0xFF0D2A17) else Color(0xFF2A1D0C), RoundedCornerShape(10.dp))
        .padding(horizontal = 8.dp, vertical = 2.dp)
)

@Composable
private fun GmailSection(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(store.gmail) }
    var pass by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(store.gmailOk && store.gmailPassEnc.isNotEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    Section("Gmail sender", trailing = { Pill(if (ok) "Connected" else "Not connected", ok) }) {
        OutlinedTextField(
            address, { address = it.trim(); msg = null }, label = { Text("Gmail address") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            pass, { pass = it; msg = null },
            label = { Text(if (ok) "App password (saved)" else "App password") },
            placeholder = { Text("xxxx xxxx xxxx xxxx") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            OutlinedButton(enabled = !busy, onClick = {
                val p = pass.replace(" ", "")
                when {
                    !address.endsWith("@gmail.com", ignoreCase = true) || !EMAIL.matches(address) -> msg = "Enter a Gmail address" to false
                    !Regex("^[a-zA-Z]{16}$").matches(p) -> msg = "App passwords are 16 letters" to false
                    else -> {
                        busy = true
                        msg = "Logging in…" to true
                        scope.launch {
                            val err = withContext(Dispatchers.IO) { runCatching { Mailer.check(address, p) }.exceptionOrNull() }
                            busy = false
                            if (err == null) {
                                store.gmail = address
                                store.gmailPassEnc = Crypto.encrypt(p)
                                store.gmailOk = true
                                store.gmailCheckedAt = System.currentTimeMillis()
                                store.log("Gmail connected: $address")
                                ok = true; pass = ""
                                msg = "Connected" to true
                            } else {
                                msg = "Gmail refused the login. Check the address and app password." to false
                            }
                        }
                    }
                }
            }) { Text(if (ok) "Reconnect" else "Connect") }
            TextButton(onClick = {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/apppasswords")))
            }) { Text("Create an app password") }
        }
        msg?.let { Hint(it.first, if (it.second) Mist else Err) }
        Hint("Needs 2-Step Verification on your Google account. Stored encrypted on this phone and tested once a day.")
    }
}

@Composable
private fun MessageSection(store: Store) {
    var text by remember { mutableStateOf(store.message) }
    var drive by remember { mutableStateOf(store.oneDrive) }
    var gps by remember { mutableStateOf(store.includeGps) }

    Section("Message") {
        OutlinedTextField(
            text, { text = it; store.message = it }, label = { Text("Your last words") },
            minLines = 4, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            drive, { drive = it.trim(); store.oneDrive = it.trim() }, label = { Text("OneDrive link") },
            placeholder = { Text("https://1drv.ms/f/…") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth()
        )
        if (drive.isNotBlank() && !drive.startsWith("https://")) Hint("Links should start with https://", Err)
        Hint("Set the OneDrive share to \"Anyone with the link\" so your contacts can open it.")
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Text("Include last known GPS location", color = Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Switch(gps, { gps = it; store.includeGps = it }, colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF1F7A40)))
        }
        val preview = remember(text, drive, gps) { Composer.text(store) }
        val parts = if (preview.length <= 160) 1 else (preview.length + 152) / 153
        Text("Preview", fontSize = 12.sp, color = Mist, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
        Text(
            preview, fontSize = 12.sp, color = Color(0xFFC9CCC7),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFF2A2E2B), RoundedCornerShape(8.dp))
                .padding(8.dp)
        )
        Hint("${preview.length} characters · $parts SMS per contact")
    }
}

@Composable
private fun SmsSection(store: Store) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(store.smsContacts) }
    var mine by remember { mutableStateOf(store.myPhone) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data
        if (res.resultCode == Activity.RESULT_OK && uri != null) {
            ctx.contentResolver.query(
                uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val contact = SmsContact(c.getString(0) ?: "Contact", c.getString(1).replace(" ", ""))
                    if (list.none { it.number == contact.number }) {
                        list = list + contact
                        store.smsContacts = list
                    }
                }
            }
        }
    }

    Section("SMS contacts") {
        if (list.isEmpty()) Hint("No contacts yet")
        list.forEach { c ->
            Chip(c.name, c.number) { list = list - c; store.smsContacts = list }
        }
        OutlinedButton(
            onClick = { picker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) },
            modifier = Modifier.padding(top = 8.dp)
        ) { Text("Choose from contacts") }
        OutlinedTextField(
            mine, { mine = it.trim(); store.myPhone = it.trim() }, label = { Text("Your own number (for tests)") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
        )
    }
}

@Composable
private fun EmailSection(store: Store) {
    var list by remember { mutableStateOf(store.emails) }
    var input by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }

    Section("Email recipients") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                input, { input = it.trim(); err = "" }, label = { Text("Email address") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = {
                when {
                    !EMAIL.matches(input) -> err = "Enter a valid email address"
                    list.any { it.equals(input, ignoreCase = true) } -> err = "Already added"
                    else -> { list = list + input; store.emails = list; input = "" }
                }
            }) { Text("Add") }
        }
        if (err.isNotEmpty()) Hint(err, Err)
        list.forEach { e -> Chip(e, null) { list = list - e; store.emails = list } }
    }
}

@Composable
private fun Chip(title: String, sub: String?, onRemove: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .background(Color(0xFF0F1211), RoundedCornerShape(8.dp))
            .border(1.dp, Color(0xFF222723), RoundedCornerShape(8.dp))
            .padding(start = 10.dp)
    ) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(title, fontSize = 14.sp, color = Ink)
            sub?.let { Text(it, fontSize = 12.sp, color = Mist) }
        }
        IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, "Remove", tint = Mist) }
    }
}

private fun granted(ctx: Context, p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

@SuppressLint("BatteryLife")
@Composable
private fun PermissionsSection(ctx: Context, tick: Int) {
    var local by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { local++ }
    val askOne = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { local++ }
    val refresh = tick + local
    val pm = ctx.getSystemService(PowerManager::class.java)

    fun appSettings() = ctx.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
    )

    Section("Permissions") {
        key(refresh) {
            PermRow("Send SMS", granted(ctx, Manifest.permission.SEND_SMS)) {
                ask.launch(arrayOf(Manifest.permission.SEND_SMS))
            }
            PermRow("Location", granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)) {
                ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            PermRow("Location, all the time", granted(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
                if (granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)) askOne.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            PermRow("Notifications", granted(ctx, Manifest.permission.POST_NOTIFICATIONS)) {
                ask.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
            PermRow("Battery: unrestricted", pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                Text("Samsung: never sleeping apps", fontSize = 13.sp, color = Ink, modifier = Modifier.weight(1f))
                Text("Open", fontSize = 13.sp, color = Warn, modifier = Modifier.clickable { appSettings() })
            }
            Hint("Samsung: Settings › Battery › Background usage limits › Never sleeping apps › add Tombstone. Never force-stop Tombstone: that cancels its alarms.")
        }
    }
}

@Composable
private fun key(k: Int, content: @Composable () -> Unit) = androidx.compose.runtime.key(k) { content() }

@Composable
private fun PermRow(label: String, ok: Boolean, onGrant: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
        Text(label, fontSize = 13.sp, color = Ink, modifier = Modifier.weight(1f))
        if (ok) Text("Allowed", fontSize = 13.sp, color = Ok)
        else Text("Grant", fontSize = 13.sp, color = Warn, modifier = Modifier.clickable(onClick = onGrant))
    }
}

private fun fmt(t: Long) = if (t <= 0) "—" else SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault()).format(Date(t))

@Composable
private fun TimerSection(store: Store, tick: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    var local by remember { mutableIntStateOf(0) }

    Section("Timer") {
        key(tick + local) {
            when {
                store.triggered -> Hint("Fired ${fmt(store.triggeredAt)}", Err)
                store.armed -> {
                    Hint("Fires ${fmt(store.deadline)} unless you check in")
                    Hint("Next background check: ${fmt(store.nextCheckAt)}")
                }
                else -> Hint("Not armed. Tap the stone to set the timer.")
            }
            if (store.fixAt > 0) Hint("Last GPS fix: ${fmt(store.fixAt)} (±${store.accuracy.toInt()} m)")
            Hint("Battery saver: checks once a day while more than 24h remain, hourly until the last 3 hours, then every 15 minutes. The deadline itself is an exact alarm.")
            if (store.armed) {
                OutlinedButton(onClick = { confirm = true }, modifier = Modifier.padding(top = 8.dp)) { Text("Disarm switch") }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Disarm Tombstone?") },
            text = { Text("No messages will be sent until you arm it again.") },
            confirmButton = {
                TextButton(onClick = { Scheduler.disarm(ctx); confirm = false; local++; onChanged() }) { Text("Disarm") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun TestSection(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var busy by remember { mutableStateOf(false) }

    OutlinedButton(
        enabled = !busy,
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        onClick = {
            busy = true
            status = "Sending test…" to true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    val notes = mutableListOf<String>()
                    if (store.includeGps) Locator.fix(ctx, precise = true)
                    val text = Composer.text(store, test = true)
                    if (store.myPhone.isNotBlank()) {
                        Sms.send(ctx, store.myPhone, text); notes += "SMS sent to ${store.myPhone}"
                    } else notes += "No SMS: add your own number above"
                    val pass = Crypto.decrypt(store.gmailPassEnc)
                    if (store.gmail.isNotBlank() && pass != null) {
                        runCatching { Mailer.send(store.gmail, pass, listOf(store.gmail), Composer.subject(store, true), text) }
                            .onSuccess { notes += "Email sent to ${store.gmail}" }
                            .onFailure { notes += "Email failed: ${it.message}" }
                    } else notes += "No email: connect Gmail first"
                    notes.joinToString("\n")
                }
                busy = false
                store.log("Test sent")
                status = result to !result.contains("failed")
            }
        }
    ) { Text("Send a test to myself") }
    status?.let { Hint(it.first, if (it.second) Mist else Err) }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun LogSection(store: Store, tick: Int) {
    Section("Activity") {
        key(tick) {
            val log = store.log
            if (log.isEmpty()) Hint("Nothing yet")
            log.take(25).forEach { Text(it, fontSize = 11.sp, color = Mist, modifier = Modifier.padding(vertical = 1.dp)) }
        }
    }
}
