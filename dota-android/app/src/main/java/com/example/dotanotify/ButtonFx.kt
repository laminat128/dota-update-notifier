package com.example.dotanotify

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable

/**
 * Общий визуальный отклик для всех кнопок: цвет меняется в момент нажатия
 * и поверх проходит ripple-волна. Цвета подстраиваются под тёмную/светлую тему.
 */
object ButtonFx {
    fun background(context: Context, fill: Int, stroke: Int?, radiusPx: Float): Drawable {
        val light = Theme.isLight(context)
        val pressedFill = blend(fill, if (light) Color.BLACK else Color.WHITE, 0.18f)

        val states = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(context, pressedFill, stroke, radiusPx))
            addState(intArrayOf(), shape(context, fill, stroke, radiusPx))
        }
        val rippleColor = if (light) {
            Color.argb(55, 0, 0, 0)
        } else {
            Color.argb(70, 255, 255, 255)
        }
        return RippleDrawable(
            ColorStateList.valueOf(rippleColor),
            states,
            shape(context, Color.WHITE, null, radiusPx),
        )
    }

    private fun shape(context: Context, fill: Int, stroke: Int?, radiusPx: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(fill)
            if (stroke != null) {
                setStroke((2 * context.resources.displayMetrics.density).toInt(), stroke)
            }
        }

    private fun blend(color: Int, other: Int, amount: Float): Int {
        fun channel(value: Int, shift: Int) = (value shr shift) and 0xFF
        fun mix(shift: Int) = (
            channel(color, shift) * (1f - amount) + channel(other, shift) * amount
            ).toInt().coerceIn(0, 255)
        return Color.argb(channel(color, 24), mix(16), mix(8), mix(0))
    }
}
