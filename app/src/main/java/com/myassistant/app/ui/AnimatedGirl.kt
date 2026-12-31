package com.myassistant.app.ui

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.myassistant.app.R
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

// All positions are pixels in the 454 x 607 character.jpg
private const val W = 454f
private const val H = 607f
private const val COLS = 30
private const val ROWS = 40

@Composable
fun AnimatedGirl(state: AssistantState) {
    val context = LocalContext.current
    val bitmap = remember {
        BitmapFactory.decodeResource(context.resources, R.drawable.character,
            BitmapFactory.Options().apply { inScaled = false })
    }
    val current by rememberUpdatedState(state)
    var time by remember { mutableLongStateOf(0L) }
    var blink by remember { mutableFloatStateOf(0f) }
    var mouth by remember { mutableFloatStateOf(0f) }
    var brow by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var nextBlink = 0L
        var nextShape = 0L
        var target = 0f
        while (true) withFrameMillis { now ->
            if (nextBlink == 0L) nextBlink = now + 3000
            val p = (now - nextBlink) / 200f
            blink = if (p in 0f..1f) sin(p * PI).toFloat() else 0f
            if (p > 1f) nextBlink = now + Random.nextLong(3000, 4000)
            if (now >= nextShape) {
                target = if (current == AssistantState.SPEAKING) Random.nextFloat() else 0f
                nextShape = now + 110
            }
            mouth += (target - mouth) * 0.3f
            val browTarget = when (current) {
                AssistantState.LISTENING -> 1f
                AssistantState.SPEAKING -> 0.5f + 0.5f * sin(now / 500f)
                AssistantState.THINKING -> 0.7f
                AssistantState.IDLE -> 0f
            }
            brow += (browTarget - brow) * 0.08f
            time = now
        }
    }

    val verts = remember { FloatArray((COLS + 1) * (ROWS + 1) * 2) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }

    Canvas(Modifier.aspectRatio(W / H, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(28.dp))) {
        val t = time / 1000f
        drawIntoCanvas { compose ->
            val c = compose.nativeCanvas
            c.save()
            c.scale(size.width / W, size.height / H)
            // Breathing and a gentle head sway
            val breath = 1.015f + 0.008f * sin(t * 1.6f)
            c.scale(breath, breath, W / 2, H)
            c.rotate(0.6f * sin(t * 0.7f), W / 2, H)

            val gesture = if (current == AssistantState.SPEAKING) 6f else 2.5f
            var i = 0
            for (row in 0..ROWS) for (col in 0..COLS) {
                val x = col * W / COLS
                val y = row * H / ROWS
                val hand = near(x, y, 140f, 215f, 45f)
                val brows = near(x, y, 230f, 157f, 16f) + near(x, y, 298f, 143f, 16f)
                verts[i++] = x + hand * gesture * sin(t * 2.4f)
                verts[i++] = y + hand * gesture * 0.4f * sin(t * 3.1f) - brows * 4f * brow
            }
            c.drawBitmapMesh(bitmap, COLS, ROWS, verts, 0, null, 0, paint)

            if (mouth > 0.05f) drawMouth(c, bitmap, paint, mouth * 7f)
            if (blink > 0.05f) {
                drawLid(c, paint, 229f, 189f, 18f, 12f, blink)
                drawLid(c, paint, 302f, 175f, 17f, 12f, blink)
            }
            c.restore()
        }
    }
}

private fun near(x: Float, y: Float, cx: Float, cy: Float, r: Float): Float =
    exp(-((x - cx) * (x - cx) + (y - cy) * (y - cy)) / (r * r))

private fun drawMouth(c: Canvas, bitmap: android.graphics.Bitmap, paint: Paint, open: Float) {
    // Move the lower lip and chin down
    val lower = Path().apply {
        moveTo(257f, 238f); quadTo(278f, 240f, 298f, 229f)
        quadTo(292f, 264f, 279f, 264f); quadTo(262f, 262f, 257f, 238f); close()
    }
    c.save()
    c.clipPath(lower)
    c.drawBitmap(bitmap, 0f, open, paint)
    c.restore()
    // Fill the gap with the inside of the mouth
    val inside = Path().apply {
        moveTo(261f, 237.5f); quadTo(278f, 239f, 294f, 231f)
        quadTo(279f, 239f + open * 2, 261f, 237.5f); close()
    }
    paint.style = Paint.Style.FILL
    paint.color = 0xFF6E2A2A.toInt()
    c.drawPath(inside, paint)
}

private fun drawLid(c: Canvas, paint: Paint, cx: Float, cy: Float, rx: Float, ry: Float, amount: Float) {
    c.save()
    c.rotate(-11f, cx, cy)
    val edge = cy - ry + 2 * ry * 0.85f * amount
    val lid = Path().apply {
        moveTo(cx - rx, cy)
        cubicTo(cx - rx, cy - ry * 1.35f, cx + rx, cy - ry * 1.35f, cx + rx, cy)
        quadTo(cx, 2 * edge - cy, cx - rx, cy)
        close()
    }
    paint.style = Paint.Style.FILL
    paint.color = 0xFFF5BD98.toInt()
    c.drawPath(lid, paint)
    val lash = Path().apply { moveTo(cx - rx, cy); quadTo(cx, 2 * edge - cy, cx + rx, cy) }
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2.5f
    paint.color = 0xFF2A1712.toInt()
    c.drawPath(lash, paint)
    paint.style = Paint.Style.FILL
    c.restore()
}
