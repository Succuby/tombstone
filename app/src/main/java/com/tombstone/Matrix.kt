package com.tombstone

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

val MatrixGreen = Color(0xFF00FF41)
val MatrixRed = Color(0xFFFF1A1A)

private const val GLYPHS = "ｦｱｳｴｵｶｷｹｺｻｼｽｾｿﾀﾂﾃﾅﾆﾇﾈﾊﾋﾎﾏﾐﾑﾒﾓﾔﾕﾗﾘﾜ0123456789Z:・.=*+-<>¦"
private fun glyph(rnd: Random) = GLYPHS[rnd.nextInt(GLYPHS.length)]

// The red time surfaces from the code every 20 seconds and stays for 5.
private const val REVEAL_EVERY = 20f
private const val REVEAL_FOR = 5f
private const val FIRST_REVEAL = 1.6f

/** Falling columns of glyphs: each column has a head that drops at its own speed, trailing a fading tail. */
private class Rain(val cols: Int, val rows: Int, val cell: Float) {
    private val rnd = Random(System.nanoTime())
    val chars = Array(cols) { CharArray(rows) { glyph(rnd) } }
    val head = FloatArray(cols) { -rnd.nextFloat() * rows }
    val speed = FloatArray(cols) { 6f + rnd.nextFloat() * 16f }
    val trail = IntArray(cols) { 8 + rnd.nextInt(22) }

    fun step(dt: Float) {
        for (c in 0 until cols) {
            head[c] += speed[c] * dt
            if (head[c] - trail[c] > rows) {
                head[c] = -rnd.nextFloat() * rows * 0.6f
                speed[c] = 6f + rnd.nextFloat() * 16f
                trail[c] = 8 + rnd.nextInt(22)
            }
        }
        repeat((cols * rows * dt * 0.8f).toInt() + 1) {
            chars[rnd.nextInt(cols)][rnd.nextInt(rows)] = glyph(rnd)
        }
    }
}

/** "3D 04:12:09", or "04:12:09" under a day. */
fun formatClock(ms: Long): String {
    val s = (ms.coerceAtLeast(0) + 999) / 1000
    val d = s / 86400
    val hms = "%02d:%02d:%02d".format((s / 3600) % 24, (s / 60) % 60, s % 60)
    return if (d > 0) "${d}D $hms" else hms
}

/**
 * Full-screen code rain. [brightness] dims it behind the start panel. When [redText] returns
 * non-null, that text resolves out of the rain in red every 20 seconds, counted from [revealKey].
 */
@Composable
fun MatrixRain(brightness: Float, redText: (() -> String)?, revealKey: Any, modifier: Modifier = Modifier) {
    var rain by remember { mutableStateOf<Rain?>(null) }
    var frame by remember { mutableLongStateOf(0L) }
    var revealStart by remember { mutableLongStateOf(0L) }
    val text by rememberUpdatedState(redText)
    val bright by rememberUpdatedState(brightness)
    val rnd = remember { Random(42) }
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
    }
    val redPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); textAlign = Paint.Align.CENTER }
    }
    val one = CharArray(1)

    LaunchedEffect(revealKey) { revealStart = 0L }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) rain?.step(((now - last) / 1e9f).coerceAtMost(0.1f))
                last = now
                if (revealStart == 0L) revealStart = now
                frame = now
            }
        }
    }

    Canvas(
        modifier.onSizeChanged {
            val cell = it.width / 26f
            rain = Rain(26, (it.height / cell).toInt() + 2, cell)
        }
    ) {
        drawRect(Color.Black)
        val r = rain ?: return@Canvas
        val now = frame
        val green = MatrixGreen.toArgb()
        paint.textSize = r.cell * 0.9f
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            for (c in 0 until r.cols) {
                val x = (c + 0.5f) * r.cell
                val headRow = r.head[c].toInt()
                for (k in 0..r.trail[c]) {
                    val row = headRow - k
                    if (row < 0 || row >= r.rows) continue
                    val fade = (1f - k.toFloat() / r.trail[c]).pow(1.6f) * bright
                    if (k == 0) {
                        paint.color = 0xFFD9FFE2.toInt()
                        paint.alpha = (255 * bright).toInt()
                    } else {
                        paint.color = green
                        paint.alpha = (255 * fade * 0.85f).toInt()
                    }
                    one[0] = r.chars[c][row]
                    nc.drawText(one, 0, 1, x, (row + 0.85f) * r.cell, paint)
                }
            }

            val msg = text?.invoke() ?: return@drawIntoCanvas
            val elapsed = (now - revealStart) / 1e9f - FIRST_REVEAL
            if (elapsed < 0f) return@drawIntoCanvas
            val phase = elapsed % REVEAL_EVERY
            if (phase > REVEAL_FOR) return@drawIntoCanvas

            val fadeIn = (phase / 0.3f).coerceAtMost(1f)
            val fadeOut = ((REVEAL_FOR - phase) / 0.5f).coerceIn(0f, 1f)
            val vis = min(fadeIn, fadeOut)
            val big = min(size.width / (msg.length + 1.5f), r.cell * 2.6f)
            val y = size.height * 0.45f
            val left = size.width / 2f - big * msg.length / 2f

            // Dark band so the red reads over the rain.
            drawRect(Color.Black.copy(alpha = 0.7f * vis), topLeft = Offset(0f, y - big * 2.2f),
                size = Size(size.width, big * 3.4f))

            redPaint.textSize = big
            for (i in msg.indices) {
                val x = left + (i + 0.5f) * big
                val lockAt = 0.25f + i * 0.07f
                val unlockAt = REVEAL_FOR - 0.9f + i * 0.04f
                val locked = phase in lockAt..unlockAt
                val ch = if (locked || msg[i] == ' ') msg[i] else glyph(rnd)
                // Short red drip trailing above each character.
                paint.textSize = big * 0.55f
                paint.color = MatrixRed.toArgb()
                for (k in 1..3) {
                    paint.alpha = (90 * vis / k).toInt()
                    one[0] = glyph(rnd)
                    nc.drawText(one, 0, 1, x, y - big * (0.35f + 0.55f * k), paint)
                }
                redPaint.color = if (locked) MatrixRed.toArgb() else 0xFFFF8080.toInt()
                redPaint.alpha = (255 * vis * if (locked) 1f else 0.7f).toInt()
                redPaint.setShadowLayer(big * 0.35f, 0f, 0f, MatrixRed.copy(alpha = vis).toArgb())
                one[0] = ch
                nc.drawText(one, 0, 1, x, y, redPaint)
            }
        }
    }
}
