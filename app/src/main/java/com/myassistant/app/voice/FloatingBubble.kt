package com.myassistant.app.voice

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.ImageView
import com.myassistant.app.R
import kotlin.math.abs

/** Round character icon over other apps. Tap to talk, drag to the bottom to close the app. */
class FloatingBubble(
    private val context: Context,
    private val onTap: () -> Unit,
    private val onDismiss: () -> Unit
) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var view: ImageView? = null

    fun show() {
        if (view != null) return
        val size = (68 * context.resources.displayMetrics.density).toInt()
        val params = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 0; y = 300 }

        val icon = ImageView(context)
        val source = BitmapFactory.decodeResource(context.resources, R.drawable.character_cut,
            BitmapFactory.Options().apply { inScaled = false })
        icon.setImageBitmap(Bitmap.createBitmap(source, 150, 80, 230, 230))
        icon.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFF2A1B5E.toInt())
            setStroke(6, 0xFF22D3EE.toInt())
        }
        icon.clipToOutline = true

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        icon.setOnTouchListener { v, e ->
            val bottom = context.resources.displayMetrics.heightPixels * 0.82f
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    params.x = startX + dx.toInt()
                    params.y = startY + dy.toInt()
                    v.alpha = if (e.rawY > bottom) 0.35f else 1f // faded means release to close
                    wm.updateViewLayout(v, params)
                }
                MotionEvent.ACTION_UP -> if (!moved) onTap() else if (e.rawY > bottom) onDismiss()
            }
            true
        }
        runCatching { wm.addView(icon, params); view = icon }
    }

    fun hide() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }
}
