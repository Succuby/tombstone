package com.tombstone

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val Green = MatrixGreen
val Mist = Color(0xFF5E8F68)
private val Mono = FontFamily.Monospace
private val PillBlue = Color(0xFF1E5BFF)
private val PillRed = Color(0xFFE01818)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Catch up in case an alarm was missed (for example after a force stop).
        Store(this).let {
            when {
                it.armed && System.currentTimeMillis() >= it.deadline -> TriggerService.fire(this)
                it.armed -> Scheduler.schedule(this)
            }
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Green, background = Color.Black, surface = Color(0xFF050A06))) {
                MatrixScreen()
            }
        }
    }
}

private fun readView(ctx: Context, now: Long): SwitchView {
    val s = Store(ctx)
    return SwitchView(s.armed, s.triggered, s.durationMs, s.deadline, now)
}

@Composable
private fun MatrixScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var refresh by remember { mutableLongStateOf(0L) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var pills by remember { mutableStateOf(false) }
    var revealKey by remember { mutableIntStateOf(0) }
    val view = remember(now, refresh) { readView(ctx, now) }
    val inCode = view.armed || view.triggered

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1000)
            }
        }
    }

    fun fixGps() = scope.launch(Dispatchers.IO) { if (Store(ctx).includeGps) Locator.fix(ctx, precise = false) }

    fun start(ms: Long) {
        Scheduler.arm(ctx, ms)
        Store(ctx).log("Armed for ${Scheduler.formatSpan(ms)}")
        revealKey++
        refresh++
        fixGps()
    }

    // Red pill: proof of life, the countdown starts over from the set time.
    fun redPill() {
        pills = false
        val s = Store(ctx)
        if (s.triggered) {
            Scheduler.arm(ctx, s.durationMs)
            s.log("Re-armed after firing")
        } else Scheduler.reset(ctx)
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        revealKey++
        refresh++
        fixGps()
    }

    // Blue pill: stop the timer and wake up back at the start screen.
    fun bluePill() {
        pills = false
        Scheduler.disarm(ctx)
        refresh++
    }

    val brightness by animateFloatAsState(if (inCode) 1f else 0.35f, tween(1800), label = "rain")
    val deadline = view.deadline
    val triggered = view.triggered

    Box(
        Modifier.fillMaxSize().background(Color.Black).then(
            if (inCode) Modifier.pointerInput(Unit) {
                detectTapGestures(onLongPress = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    pills = true
                })
            } else Modifier
        )
    ) {
        MatrixRain(
            brightness = brightness,
            redText = if (inCode) {
                { if (triggered) "MESSAGES SENT" else formatClock(deadline - System.currentTimeMillis()) }
            } else null,
            revealKey = revealKey,
            modifier = Modifier.fillMaxSize()
        )

        // Once started, the panel dissolves into the code.
        AnimatedVisibility(
            !inCode,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(900)) + scaleIn(tween(900), initialScale = 1.08f),
            exit = fadeOut(tween(1400)) + scaleOut(tween(1400), targetScale = 0.85f)
        ) {
            StartPanel(initial = view.durationMs, onStart = ::start)
        }

        AnimatedVisibility(
            !inCode,
            modifier = Modifier.align(Alignment.TopEnd),
            enter = fadeIn(), exit = fadeOut()
        ) {
            IconButton(onClick = { settings = true }, modifier = Modifier.statusBarsPadding().padding(8.dp)) {
                Icon(Icons.Filled.Settings, "Settings", tint = Mist)
            }
        }

        AnimatedVisibility(pills, enter = fadeIn(tween(400)), exit = fadeOut(tween(300))) {
            BackHandler { pills = false }
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f))
                    .clickable(remember { MutableInteractionSource() }, null) { pills = false },
                contentAlignment = Alignment.Center
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill(PillBlue, Color(0xFF8FB0FF), "STOP", tilt = -28f, onClick = ::bluePill)
                    Pill(PillRed, Color(0xFFFF9A8F), "RESET", tilt = 28f, onClick = ::redPill)
                }
            }
        }

        AnimatedVisibility(
            settings,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut()
        ) {
            BackHandler { settings = false }
            SettingsScreen(onBack = { settings = false; refresh++ }, onChanged = { refresh++ })
        }
    }
}

@Composable
private fun Pill(color: Color, light: Color, label: String, tilt: Float, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val dark = Color(color.red * 0.45f, color.green * 0.45f, color.blue * 0.45f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.rotate(tilt).size(width = 92.dp, height = 38.dp)
                .shadow(22.dp, shape, ambientColor = color, spotColor = color)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(light, color, dark)))
                .clickable(onClick = onClick)
        ) {
            Box(
                Modifier.padding(start = 16.dp, top = 6.dp).size(width = 44.dp, height = 7.dp)
                    .clip(shape).background(Color.White.copy(alpha = 0.5f))
            )
        }
        Spacer(Modifier.height(34.dp))
        Text(label, color = color, fontFamily = Mono, fontSize = 11.sp, letterSpacing = 4.sp)
    }
}

@Composable
private fun StartPanel(initial: Long, onStart: (Long) -> Unit) {
    val focus = LocalFocusManager.current
    val labels = listOf("MO", "WK", "DY", "HR", "MN")
    val max = longArrayOf(12, 4, 6, 23, 59)
    val values = remember {
        var m = initial / Scheduler.MINUTE
        val v = LongArray(5)
        v[0] = m / (30 * 1440); m -= v[0] * 30 * 1440
        v[1] = m / (7 * 1440); m -= v[1] * 7 * 1440
        v[2] = m / 1440; m -= v[2] * 1440
        v[3] = m / 60; v[4] = m - v[3] * 60
        if (initial <= 0) v[2] = 3
        mutableStateListOf(*v.toTypedArray())
    }
    val total = (values[0] * 30 * 1440 + values[1] * 7 * 1440 + values[2] * 1440 + values[3] * 60 + values[4]) * Scheduler.MINUTE
    val tooShort = total < 2 * Scheduler.HOUR

    Column(
        Modifier.padding(horizontal = 16.dp).navigationBarsPadding().imePadding()
            .background(Color.Black.copy(alpha = 0.82f), RoundedCornerShape(6.dp))
            .border(1.dp, Green.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 14.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("TOMBSTONE", color = Green, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = 8.sp)
        Text("wake up. set the countdown.", color = Mist, fontFamily = Mono, fontSize = 12.sp)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEachIndexed { i, label ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Arrow("▲") { values[i] = if (values[i] >= max[i]) 0 else values[i] + 1 }
                    TimeBox(values[i], max[i]) { values[i] = it }
                    Arrow("▼") { values[i] = if (values[i] <= 0) max[i] else values[i] - 1 }
                    Text(label, color = Mist, fontFamily = Mono, fontSize = 11.sp, letterSpacing = 2.sp)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            if (tooShort) "set at least 2h so the 1-hour warning can reach you"
            else "total ${Scheduler.formatSpan(total)}  ·  1 month = 30 days",
            color = if (tooShort) MatrixRed else Mist, fontFamily = Mono, fontSize = 11.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Box(
            Modifier.fillMaxWidth().height(48.dp)
                .border(1.dp, if (tooShort) Mist.copy(alpha = 0.4f) else Green, RoundedCornerShape(4.dp))
                .background(if (tooShort) Color.Transparent else Green.copy(alpha = 0.12f), RoundedCornerShape(4.dp))
                .clickable(enabled = !tooShort) { focus.clearFocus(); onStart(total) },
            contentAlignment = Alignment.Center
        ) {
            Text("ENTER THE CODE", color = if (tooShort) Mist else Green, fontFamily = Mono, fontSize = 15.sp, letterSpacing = 4.sp)
        }
    }
}

@Composable
private fun Arrow(symbol: String, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 52.dp, height = 36.dp).clip(RoundedCornerShape(4.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, color = Green, fontSize = 16.sp)
    }
}

/** Two-digit box: typed digits shift in from the right like a clock, capped at [max]. */
@Composable
private fun TimeBox(value: Long, max: Long, onChange: (Long) -> Unit) {
    val text = value.toString().padStart(2, '0')
    BasicTextField(
        value = TextFieldValue(text, TextRange(text.length)),
        onValueChange = { tf ->
            val digits = tf.text.filter { it.isDigit() }.takeLast(2)
            onChange((digits.toLongOrNull() ?: 0L).coerceAtMost(max))
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        textStyle = TextStyle(color = Green, fontFamily = Mono, fontSize = 24.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold),
        cursorBrush = SolidColor(Green),
        modifier = Modifier.width(52.dp)
            .border(1.dp, Green.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
            .background(Color(0xFF031A08), RoundedCornerShape(4.dp))
            .padding(vertical = 10.dp)
    )
}
