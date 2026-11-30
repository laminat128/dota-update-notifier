package com.example.dotanotify

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = color(BG)
            window.navigationBarColor = color(SURFACE)
        }
        window.setBackgroundDrawable(ColorDrawable(color(BG)))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(BG))
        }

        val back = Button(this).apply {
            text = "←"
            textSize = 20f
            isAllCaps = false
            setTextColor(color(TEXT))
            background = rounded(color(FIELD), color(BORDER))
            setOnClickListener { finish() }
            layoutParams = LinearLayout.LayoutParams(110, 96)
        }
        val title = TextView(this).apply {
            text = "История"
            textSize = 22f
            setTextColor(color(TEXT))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(28, 28, 28, 24)
            addView(back)
            addView(title)
        })

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 8, 48, 120)
        }
        val records = DotaChecker.history(this)
        if (records.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "История пуста"
                textSize = 15f
                setTextColor(color(MUTED))
                setPadding(0, 24, 0, 0)
            })
        } else {
            val parse = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru"))
            val headerFormat = SimpleDateFormat("d MMM yyyy 'г.'", Locale("ru"))
            val timeFormat = SimpleDateFormat("HH:mm", Locale("ru"))
            var previousDay = ""

            for ((stamp, text) in records) {
                val date: Date? = try {
                    if (stamp.isBlank()) null else parse.parse(stamp)
                } catch (e: Exception) {
                    null
                }
                val day = if (date != null) headerFormat.format(date) else "Ранее"
                if (day != previousDay) {
                    list.addView(TextView(this).apply {
                        this.text = day
                        textSize = 13f
                        setTextColor(color(ACCENT_TEXT))
                        setPadding(0, 28, 0, 14)
                    })
                    previousDay = day
                }
                val time = if (date != null) timeFormat.format(date) else stamp
                list.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 0, 0, 18)
                    addView(TextView(this@HistoryActivity).apply {
                        this.text = time
                        textSize = 13f
                        setTextColor(color(MUTED))
                        layoutParams = LinearLayout.LayoutParams(120, LinearLayout.LayoutParams.WRAP_CONTENT)
                    })
                    addView(TextView(this@HistoryActivity).apply {
                        this.text = text
                        textSize = 14f
                        setTextColor(if (isClientUpdate(text)) color(GOLD) else color(TEXT))
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1f,
                        )
                    })
                })
            }
        }

        val scroller = ScrollView(this).apply {
            setBackgroundColor(color(BG))
            addView(list, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(color(BG))
            addView(content, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
            addView(scroller, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ).apply { setMargins(0, 180, 0, 0) })
            addView(TextView(this@HistoryActivity).apply {
                text = "v${BuildConfig.VERSION_NAME}"
                textSize = 12f
                setTextColor(color(MUTED))
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END,
            ).apply { setMargins(0, 0, 24, 20) })
        }
        setContentView(root)
    }

    private fun isClientUpdate(title: String): Boolean =
        Regex("Обновл[её]н клиент", RegexOption.IGNORE_CASE).containsMatchIn(title)

    private fun rounded(fill: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f
            setColor(fill)
            if (stroke != null) setStroke(2, stroke)
        }

    private fun color(hex: String) = Color.parseColor(hex)

    private companion object {
        const val BG = "#161616"
        const val SURFACE = "#1A222B"
        const val TEXT = "#F3F4F7"
        const val MUTED = "#8B8B8B"
        const val ACCENT_TEXT = "#9C8AD1"
        const val FIELD = "#11161D"
        const val BORDER = "#39424D"
        const val GOLD = "#FFD700"
    }
}
