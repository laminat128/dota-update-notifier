package com.example.dotanotify

import android.animation.ObjectAnimator
import android.animation.StateListAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button

/**
 * Объёмные кнопки.
 *
 * В покое под лицевой панелью видна тёмная «подошва», а сама панель имеет
 * светлый верхний градиент. При нажатии Android сам переводит View в
 * state_pressed: подошва убирается, лицо темнеет, а stateListAnimator
 * опускает кнопку вниз — получается эффект вдавливания.
 *
 * Важно: мы не ставим OnTouchListener и не перехватываем касания, поэтому
 * обычные onClick слушатели продолжают работать.
 */
object ButtonFx {
    fun background(context: Context, fill: Int, stroke: Int?, radiusPx: Float): Drawable {
        val light = Theme.isLight(context)
        val density = context.resources.displayMetrics.density
        val depth = (if (light) 3f else 4f) * density

        val pressedFill = blend(fill, Color.BLACK, if (light) 0.22f else 0.18f)
        val shadow = blend(fill, Color.BLACK, if (light) 0.42f else 0.55f)
        val topLight = blend(fill, Color.WHITE, if (light) 0.16f else 0.10f)

        return StateListDrawable().apply {
            // Нажатие: подошва того же цвета, что лицо (не видна), лицо без отступа.
            addState(
                intArrayOf(android.R.attr.state_pressed),
                layer(context, pressedFill, pressedFill, stroke, radiusPx, topLight = blend(pressedFill, Color.WHITE, 0.06f), bottomInset = 0),
            )
            // Покой: нижняя полоска-подошва и чуть приподнятая лицевая панель.
            addState(
                intArrayOf(),
                layer(context, shadow, fill, stroke, radiusPx, topLight = topLight, bottomInset = depth.toInt()),
            )
        }
    }

    /** Обычный фон без объёма — для полей ввода и других некликабельных View. */
    fun plain(context: Context, fill: Int, stroke: Int?, radiusPx: Float): Drawable =
        shape(context, fill, stroke, radiusPx)

    /** Вешаем анимацию вдавливания на все кнопки внутри экрана или диалога. */
    fun setup(root: View) {
        if (root is Button) attach(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) setup(root.getChildAt(i))
        }
    }

    private fun layer(
        context: Context,
        shadowFill: Int,
        faceFill: Int,
        stroke: Int?,
        radiusPx: Float,
        topLight: Int,
        bottomInset: Int,
    ): LayerDrawable {
        val shadow = shape(context, shadowFill, null, radiusPx)
        val face = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(topLight, faceFill)).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            if (stroke != null) setStroke((2 * context.resources.displayMetrics.density).toInt(), stroke)
        }
        return LayerDrawable(arrayOf(shadow, face)).apply {
            // Face чуть короче снизу — поэтому подошва выглядывает внизу.
            setLayerInset(1, 0, 0, 0, bottomInset)
        }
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

    private fun attach(button: Button) {
        val down = 3f * button.resources.displayMetrics.density
        val pressed = ObjectAnimator.ofFloat(button, "translationY", 0f, down).apply { duration = 90 }
        val released = ObjectAnimator.ofFloat(button, "translationY", down, 0f).apply { duration = 140 }
        button.stateListAnimator = StateListAnimator().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), released)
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
