package com.tombstone

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** What the scene shows, read from Store once a second. */
data class SwitchView(
    val armed: Boolean,
    val triggered: Boolean,
    val durationMs: Long,
    val deadline: Long,
    val now: Long,
) {
    val remaining: Long get() = if (armed) (deadline - now).coerceAtLeast(0) else durationMs
    val elapsedFraction: Float
        get() = if (!armed || durationMs <= 0) 0f else (1f - remaining.toFloat() / durationMs).coerceIn(0f, 1f)
    val finalHour: Boolean get() = armed && remaining in 1..Scheduler.HOUR
}

// Scene coordinates match the art: a 360 x 780 canvas.
private const val ORB_X = 175f
private const val ORB_Y = 313f
private const val ORB_R = 21f
private val SLOT_X = floatArrayOf(118f, 146.5f, 175f, 203.5f, 232f)
private val FACE = Rect(102f, 440f, 248f, 610f)
private val GREEN = Color(0xFF3DFF74)

private class Layers(val back: ImageBitmap, val mono: ImageBitmap, val monoDead: ImageBitmap, val lit: ImageBitmap, val front: ImageBitmap, val moon: ImageBitmap)

private data class Star(val x: Float, val y: Float, val r: Float, val phase: Float)

@Composable
fun GraveyardScene(
    view: SwitchView,
    moonRise: Float,
    uiAlpha: Float,
    tilt: Offset,
    onHoldComplete: () -> Unit,
    onFaceTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layers = Layers(
        ImageBitmap.imageResource(R.drawable.scene_back),
        ImageBitmap.imageResource(R.drawable.scene_mono),
        ImageBitmap.imageResource(R.drawable.scene_monodead),
        ImageBitmap.imageResource(R.drawable.scene_lit),
        ImageBitmap.imageResource(R.drawable.scene_front),
        ImageBitmap.imageResource(R.drawable.scene_moon),
    )
    val stars = remember {
        val rnd = Random(7)
        List(70) { Star(rnd.nextFloat() * 360f, rnd.nextFloat() * 370f, 0.3f + rnd.nextFloat() * 0.7f, rnd.nextFloat() * 6.28f) }
    }
    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val hold = remember { Animatable(0f) }
    val holdDone by rememberUpdatedState(onHoldComplete)
    val faceTap by rememberUpdatedState(onFaceTap)

    val pulseAnim = rememberInfiniteTransition(label = "pulse")
    val beat by pulseAnim.animateFloat(
        0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "beat"
    )
    val flicker by pulseAnim.animateFloat(
        0f, 1f, infiniteRepeatable(tween(3100, easing = LinearEasing), RepeatMode.Restart), label = "flicker"
    )

    Box(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val scale = size.width / 360f
                    val oy = (size.height - 780f * scale) / 2f
                    val p = Offset(down.position.x / scale, (down.position.y - oy) / scale)
                    val onOrb = (p - Offset(ORB_X, ORB_Y)).getDistance() < 38f
                    var job: Job? = null
                    if (onOrb) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        job = scope.launch {
                            hold.snapTo(0f)
                            hold.animateTo(1f, tween(1500, easing = LinearEasing))
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            hold.snapTo(0f)
                            holdDone()
                        }
                    }
                    val up = waitForUpOrCancellation()
                    if (job?.isActive == true) {
                        job.cancel()
                        scope.launch { hold.animateTo(0f, tween(200)) }
                    }
                    if (!onOrb && up != null && FACE.contains(p)) faceTap()
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val scale = size.width / 360f
            val oy = (size.height - 780f * scale) / 2f
            fun pt(x: Float, y: Float) = Offset(x * scale, oy + y * scale)
            val sceneSize = IntSize(size.width.roundToInt(), (780f * scale).roundToInt())
            fun layer(img: ImageBitmap, shift: Float, alpha: Float = 1f, blend: BlendMode = BlendMode.SrcOver) =
                drawImage(
                    img, dstOffset = IntOffset((tilt.x * shift * scale).roundToInt(), (oy + tilt.y * shift * scale * 0.5f).roundToInt()),
                    dstSize = sceneSize, alpha = alpha, blendMode = blend
                )

            val t = if (view.triggered) 0f else if (view.armed) view.elapsedFraction.pow(1.3f) else 0.04f
            val pulse = if (view.finalHour) 0.65f + 0.35f * sin(beat * 2 * PI.toFloat()) else 1f

            // Sky
            drawRect(Color.Black)
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Black, 0.55f to Color(0xFF050707), 1f to Color(0xFF131917),
                    startY = oy, endY = oy + 410f * scale
                ),
                topLeft = Offset(0f, oy), size = Size(size.width, 410f * scale)
            )
            stars.forEach {
                val a = (0.25f + 0.25f * sin(flicker * 6.28f * 2 + it.phase)) * moonRise.coerceAtLeast(0.3f)
                drawCircle(Color(0xFFDDE3DD), it.r * scale * 0.6f, pt(it.x, it.y), alpha = a)
            }

            // Moonrise: from behind the cross, low and amber, climbing to high and pale.
            val m = FastOutSlowInEasing.transform(moonRise.coerceIn(0f, 1f))
            val mx = 192f + (285f - 192f) * m + tilt.x * 6f
            val my = 470f + (120f - 470f) * m + tilt.y * 3f
            val mr = 34f * (1.28f - 0.28f * m)
            val halo = Brush.radialGradient(
                listOf(lerp(Color(0x99E08A3C), Color(0x992C312E), m), Color.Transparent),
                center = pt(mx, my), radius = mr * 4.5f * scale
            )
            drawRect(halo, alpha = 0.9f)
            val tint = ColorMatrix().apply {
                setToScale(1f - 0.12f * m, 0.66f + 0.22f * m, 0.42f + 0.43f * m, 1f)
            }
            val d = mr * 2f / 0.96f * scale
            drawImage(
                layers.moon,
                dstOffset = IntOffset((mx * scale - d / 2).roundToInt(), (oy + my * scale - d / 2).roundToInt()),
                dstSize = IntSize(d.roundToInt(), d.roundToInt()),
                alpha = 0.55f + 0.3f * m, colorFilter = ColorFilter.colorMatrix(tint)
            )

            layer(layers.back, 4f)
            layer(if (view.triggered) layers.monoDead else layers.mono, 0f)
            if (t > 0f) layer(layers.lit, 0f, alpha = (t * 0.9f * pulse).coerceIn(0f, 1f), blend = BlendMode.Screen)

            drawOrb(this, ::pt, scale, t, pulse, view.triggered, uiAlpha)

            if (hold.value > 0f) {
                rotate(-90f, pt(ORB_X, ORB_Y)) {
                    drawArc(
                        Color(0xFF7DFFA4), 0f, 360f * hold.value, false,
                        topLeft = pt(ORB_X - 30f, ORB_Y - 30f), size = Size(60f * scale, 60f * scale),
                        style = Stroke(2.5f * scale, cap = StrokeCap.Round)
                    )
                }
            }

            drawStoneText(this, measurer, ::pt, scale, view, t, uiAlpha)

            layer(layers.front, -10f)
            val lamp = 0.18f + 0.06f * sin(flicker * 6.28f * 3) + 0.03f * sin(flicker * 6.28f * 7)
            drawCircle(
                Brush.radialGradient(listOf(Color(0xFFFFB24A), Color.Transparent), center = pt(40f - tilt.x * 10f, 290f), radius = 34f * scale),
                radius = 34f * scale, center = pt(40f - tilt.x * 10f, 290f), alpha = lamp
            )

            // Vignette
            drawRect(
                Brush.radialGradient(
                    0.55f to Color.Transparent, 1f to Color(0xEB000000),
                    center = Offset(size.width / 2, size.height * 0.46f), radius = size.height * 0.62f
                )
            )
        }
    }
}

private fun lerp(a: Color, b: Color, f: Float) = Color(
    a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f,
    a.blue + (b.blue - a.blue) * f, a.alpha + (b.alpha - a.alpha) * f
)

private fun drawOrb(ds: DrawScope, pt: (Float, Float) -> Offset, scale: Float, t: Float, pulse: Float, dead: Boolean, uiAlpha: Float) = with(ds) {
    val c = pt(ORB_X, ORB_Y)
    if (t > 0.01f) {
        val r = (30f + 55f * t) * scale
        drawCircle(
            Brush.radialGradient(listOf(GREEN.copy(alpha = 0.55f), Color.Transparent), center = c, radius = r),
            radius = r, center = c, alpha = (t * pulse * uiAlpha).coerceIn(0f, 1f)
        )
    }
    val core = if (dead) Color(0xFF2A1010) else lerp(Color(0xFF222824), Color(0xFFEAFFF0), t * uiAlpha)
    val mid = if (dead) Color(0xFF140606) else lerp(Color(0xFF101812), GREEN, t * uiAlpha)
    val rim = if (dead) Color(0xFF050202) else lerp(Color(0xFF050806), Color(0xFF05361A), t)
    drawCircle(
        Brush.radialGradient(
            0f to core, 0.38f to mid, 1f to rim,
            center = pt(ORB_X - 5f, ORB_Y - 6f), radius = ORB_R * 1.5f * scale
        ),
        radius = ORB_R * scale, center = c
    )
    drawOval(Color.White.copy(alpha = 0.2f), topLeft = pt(ORB_X - 13.5f, ORB_Y - 12f), size = Size(13f * scale, 8f * scale))
}

private fun drawStoneText(
    ds: DrawScope, measurer: TextMeasurer, pt: (Float, Float) -> Offset, scale: Float,
    view: SwitchView, t: Float, uiAlpha: Float,
) = with(ds) {
    val px = 1f / density / fontScale
    if (view.triggered) {
        val red = Color(0xFFFF5A4E)
        val style = TextStyle(
            color = red, fontFamily = FontFamily.Serif, fontSize = (21f * scale * px).sp, letterSpacing = (3f * scale * px).sp,
            shadow = Shadow(Color(0xFFFF2A2A), blurRadius = 14f * scale)
        )
        listOf("DEAD MEN" to 512f, "TELL ALL" to 542f, "TALES" to 572f).forEach { (line, y) ->
            val l = measurer.measure(line, style)
            drawText(l, topLeft = pt(175f, y) - Offset(l.size.width / 2f, l.size.height * 0.78f), alpha = uiAlpha)
        }
        return@with
    }
    var m = view.remaining / Scheduler.MINUTE + if (view.armed && view.remaining % Scheduler.MINUTE > 0) 1 else 0
    val mo = m / (30 * 1440); m -= mo * 30 * 1440
    val wk = m / (7 * 1440); m -= wk * 7 * 1440
    val d = m / 1440; m -= d * 1440
    val h = m / 60; m -= h * 60
    val values = longArrayOf(mo, wk, d, h, m)
    val color = lerp(Color(0xFFCDD0CC), Color(0xFFBEFFCD), t)
    val style = TextStyle(
        color = color, fontFamily = FontFamily.Serif, fontSize = (19f * scale * px).sp,
        shadow = Shadow(GREEN.copy(alpha = 0.6f * t), blurRadius = 10f * scale * t)
    )
    values.forEachIndexed { i, v ->
        val l = measurer.measure(v.coerceAtMost(99).toString().padStart(2, '0'), style)
        drawText(l, topLeft = pt(SLOT_X[i], 511f) - Offset(l.size.width / 2f, l.size.height / 2f), alpha = uiAlpha)
    }
    val status = when {
        view.finalHour -> "Final hour: warning sent"
        view.armed -> "Tap the stone to change"
        view.durationMs > 0 -> "Hold the orb to start"
        else -> "Tap the stone to set"
    }
    val st = TextStyle(
        color = if (view.finalHour) Color(0xFF7DFFA4) else Color(0xFF1A1B1D),
        fontFamily = FontFamily.Serif, fontSize = (9.5f * scale * px).sp, letterSpacing = (1f * scale * px).sp
    )
    val l = measurer.measure(status, st)
    drawText(l, topLeft = pt(175f, 590f) - Offset(l.size.width / 2f, l.size.height / 2f), alpha = uiAlpha)
}
