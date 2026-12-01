package com.example.dotanotify

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.StateListAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button

/**
 * Объёмные кнопки: у каждой есть «подошва»-тень и светлая грань сверху.
 * При нажатии вся кнопка опускается, тень убирается, а грань гаснет —
 * выглядит так, будто кнопка вдавилась в экран.
 */
object ButtonFx {
    fun background(context: Context, fill: Int, stroke: Int?, radiusPx: Float): Drawable =
        PressedDrawable(context, fill, stroke, radiusPx)

    /** Вешаем анимацию вдавливания на все кнопки внутри экрана или диалога. */
    fun setup(root: View) {
        if (root is Button) attach(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) setup(root.getChildAt(i))
        }
    }

    private fun attach(button: Button) {
        val density = button.resources.displayMetrics.density
        val down = 3f * density
        val rise = 2f * density
        val pressed = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(button, "translationY", 0f, down),
                ObjectAnimator.ofFloat(button, "translationZ", rise, 0f),
            )
            duration = 90
        }
        val released = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(button, "translationY", down, 0f),
                ObjectAnimator.ofFloat(button, "translationZ", 0f, rise),
            )
            duration = 140
        }
        button.stateListAnimator = StateListAnimator().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), released)
        }
        button.translationZ = rise

        val drawable = button.background as? PressedDrawable ?: return
        button.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    drawable.press()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    drawable.release()
                    true
                }
                else -> false
            }
        }
    }

    private fun blend(color: Int, other: Int, amount: Float): Int {
        fun channel(value: Int, shift: Int) = (value shr shift) and 0xFF
        fun mix(shift: Int) = (
            channel(color, shift) * (1f - amount) + channel(other, shift) * amount
            ).toInt().coerceIn(0, 255)
        return Color.argb(channel(color, 24), mix(16), mix(8), mix(0))
    }

    private class PressedDrawable(
        context: Context,
        private val fill: Int,
        private val stroke: Int?,
        private val radius: Float,
    ) : Drawable() {
        private val density = context.resources.displayMetrics.density
        private val light = Theme.isLight(context)
        private val depth = 5f * density
        private val strokeWidth = 2f * density
        private val pressedTarget = if (light) Color.BLACK else Color.WHITE
        private var progress = 0f
        private var animator: ValueAnimator? = null

        private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = this@PressedDrawable.strokeWidth
        }
        private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            val p = progress

            // Подошва: видна снизу в покое и почти полностью исчезает при нажатии.
            val offset = depth * (1f - p)
            shadowPaint.color = blend(fill, Color.BLACK, if (light) 0.42f else 0.55f)
            canvas.drawRoundRect(
                RectF(b.left.toFloat(), b.top + offset, b.right.toFloat(), b.bottom + offset),
                radius,
                radius,
                shadowPaint,
            )

            facePaint.color = blend(fill, pressedTarget, 0.16f * p)
            canvas.drawRoundRect(
                RectF(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat()),
                radius,
                radius,
                facePaint,
            )

            if (stroke != null) {
                val inset = strokeWidth / 2f
                edgePaint.color = stroke
                edgePaint.alpha = (255 * (1f - 0.35f * p)).toInt()
                canvas.drawRoundRect(
                    RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset),
                    (radius - inset).coerceAtLeast(0f),
                    (radius - inset).coerceAtLeast(0f),
                    edgePaint,
                )
            }

            // Верхняя грань подсвечена в покое и гаснет, когда кнопка вдавлена.
            val inset = 4f * density
            val line = 2f * density
            highlightPaint.color = blend(fill, Color.WHITE, if (light) 0.55f else 0.35f)
            highlightPaint.alpha = (150 * (1f - p)).toInt()
            canvas.drawRoundRect(
                RectF(b.left + inset, b.top + inset, b.right - inset, b.top + inset + line),
                radius / 2f,
                radius / 2f,
                highlightPaint,
            )
        }

        override fun setAlpha(alpha: Int) {
            facePaint.alpha = alpha
            shadowPaint.alpha = alpha
            edgePaint.alpha = alpha
            highlightPaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
        }

        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        fun press() = animateTo(1f)

        fun release() = animateTo(0f)

        private fun animateTo(target: Float) {
            if (target == progress && animator?.isRunning != true) return
            animator?.cancel()
            animator = ValueAnimator.ofFloat(progress, target).apply {
                duration = if (target == 1f) 90L else 140L
                addUpdateListener {
                    progress = it.animatedValue as Float
                    invalidateSelf()
                }
                start()
            }
        }
    }
}
