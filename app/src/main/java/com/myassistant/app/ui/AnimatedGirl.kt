package com.myassistant.app.ui

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.LinearGradient
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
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
        BitmapFactory.decodeResource(context.resources, R.drawable.character_cut,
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

    Canvas(Modifier.aspectRatio(W / H, matchHeightConstraintsFirst = true)) {
        val t = time / 1000f
        val mid = Offset(size.width * 0.55f, size.height * 0.38f)
        val r = size.width * 0.5f
        fun halo(color: Color, radius: Float) = drawCircle(
            Brush.radialGradient(listOf(color, Color.Transparent), mid, radius), radius, mid
        )
        when (current) {
            AssistantState.IDLE -> halo(Color(0x66F5C26B), r * (1f + 0.05f * sin(t * 1.5f)))
            AssistantState.LISTENING -> {
                halo(Color(0x9922D3EE), r * 1.1f)
                repeat(3) {
                    val p = (t * 0.8f + it / 3f) % 1f // rings move inward while listening
                    drawCircle(Color(0xFF22D3EE).copy(alpha = p * 0.7f), r * (1.3f - 0.6f * p), mid, style = Stroke(5f))
                }
            }
            AssistantState.THINKING -> {
                halo(Color(0x88818CF8), r)
                repeat(8) {
                    val a = t * 2f + it * 0.785f
                    drawCircle(Color(0xFFA5B4FC), 8f, mid + Offset(cos(a), sin(a)) * (r * 0.95f))
                }
            }
            AssistantState.SPEAKING -> {
                halo(Color(0xAAEC4899), r * (1.05f + 0.2f * mouth))
                repeat(3) {
                    val p = (t * 0.9f + it / 3f) % 1f // waves move outward while speaking
                    drawCircle(Color(0xFFC084FC).copy(alpha = (1 - p) * 0.8f), r * (0.6f + 0.8f * p), mid, style = Stroke(8f))
                }
            }
        }
        drawIntoCanvas { compose ->
            val c = compose.nativeCanvas
            c.save()
            c.scale(size.width / W, size.height / H)
            c.saveLayer(0f, 0f, W, H, null)
            c.save()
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
            // Fade the edges so she blends into the screen
            fade(c, 0f, H, 0f, H - 130f)
            fade(c, 0f, 0f, 35f, 0f)
            fade(c, W, 0f, W - 35f, 0f)
            c.restore()
            c.restore()
        }
    }
}

private fun fade(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
    val p = Paint().apply {
        shader = LinearGradient(x0, y0, x1, y1, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    c.drawRect(0f, 0f, W, H, p)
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
