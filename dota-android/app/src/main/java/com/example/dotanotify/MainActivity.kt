package com.example.dotanotify

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var urlButton: Button
    private lateinit var urlCheck: TextView
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val currentUrl = prefs.getString(Config.KEY_URL, BuildConfig.EVENTS_URL) ?: BuildConfig.EVENTS_URL

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = color(BG)
            window.navigationBarColor = color(SURFACE)
        }
        window.setBackgroundDrawable(ColorDrawable(color(BG)))

        val margin = 48
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(BG))
            setPadding(margin, 48, margin, 48)
        }

        root.addView(TextView(this).apply {
            text = "Обновления Dota 2"
            textSize = 22f
            setTextColor(color(TEXT))
            setPadding(0, 0, 0, 32)
        })

        status = TextView(this).apply {
            textSize = 15f
            setTextColor(color(TEXT))
            setPadding(0, 0, 0, 32)
        }
        root.addView(status)

        urlButton = Button(this).apply {
            text = "Адрес JSON"
            textSize = 14f
            isAllCaps = false
            setTextColor(color(TEXT))
            background = rounded(color(FIELD), color(BORDER))
            setOnClickListener { showUrlDialog(currentUrl()) }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        urlCheck = TextView(this).apply {
            text = "✓"
            textSize = 22f
            setTextColor(color(OK))
            setPadding(12, 0, 0, 0)
            visibility = View.GONE
        }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(urlButton)
            addView(urlCheck)
        })

        root.addView(space(16))

        val check = Button(this).apply {
            text = "Проверить сейчас"
            style(this, primary = true)
            setOnClickListener {
                executor.execute {
                    val result = DotaChecker.check(this@MainActivity)
                    runOnUiThread {
                        refreshStatus()
                        val message = when {
                            result.error != null -> "Ошибка: ${result.error}"
                            result.count > 0 -> "Новых событий: ${result.count}"
                            else -> "Обновлений нет"
                        }
                        toast(message)
                    }
                }
            }
        }
        root.addView(check)

        root.addView(Button(this).apply {
            text = "Тестовое уведомление"
            style(this)
            setOnClickListener {
                Notifications.test(this@MainActivity)
                toast("Уведомление отправлено")
            }
        })

        root.addView(Button(this).apply {
            text = "Открыть патчноуты"
            style(this)
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Config.PATCHES_URL)))
            }
        })

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            root.addView(Button(this).apply {
                text = "Разрешить уведомления"
                style(this)
                setOnClickListener {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
                }
            })
        }

        if (!DotaScheduler.isIgnoringBatteryOptimizations(this)) {
            root.addView(Button(this).apply {
                text = "Не оптимизировать батарею"
                style(this)
                setOnClickListener { DotaScheduler.requestIgnoreBatteryOptimizations(this@MainActivity) }
            })
        }

        setContentView(ScrollView(this).apply {
            setBackgroundColor(color(BG))
            addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })

        Notifications.ensureChannel(this)
        DotaScheduler.schedule(this)
        refreshStatus()
        validateUrl(currentUrl)
        executor.execute {
            DotaChecker.check(this)
            runOnUiThread { refreshStatus() }
        }
    }

    private fun showUrlDialog(current: String) {
        val input = EditText(this).apply {
            setText(current)
            setSelection(text.length)
            setTextColor(color(TEXT))
            setHintTextColor(color(MUTED))
            setHint("https://...")
            setPadding(24, 20, 24, 20)
            textSize = 14f
            background = rounded(color(FIELD), color(BORDER))
        }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Смените адрес")
            .setMessage("Вставьте ссылку на dota-events.json")
            .setView(input)
            .setPositiveButton("Сохранить") { _, _ ->
                val value = input.text.toString().trim()
                if (value.isBlank()) {
                    toast("Адрес не может быть пустым")
                } else {
                    getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
                        .edit().putString(Config.KEY_URL, value).apply()
                    validateUrl(value) { ok ->
                        toast(if (ok) "Адрес сохранён и проверен" else "Адрес сохранён, но не отвечает")
                    }
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun validateUrl(url: String, onResult: ((Boolean) -> Unit)? = null) {
        executor.execute {
            val ok = isUrlWorking(url)
            runOnUiThread {
                urlCheck.visibility = if (ok) View.VISIBLE else View.GONE
                onResult?.invoke(ok)
            }
        }
    }

    private fun isUrlWorking(url: String): Boolean {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.requestMethod = "GET"
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                false
            } else {
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                JSONObject(body).has("events")
            }
        } catch (e: Exception) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    private fun currentUrl(): String =
        getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
            .getString(Config.KEY_URL, BuildConfig.EVENTS_URL) ?: BuildConfig.EVENTS_URL

    private fun refreshStatus() {
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val check = prefs.getString(Config.KEY_LAST_CHECK, "") ?: ""
        val last = prefs.getString(Config.KEY_LAST_TITLE, "") ?: ""
        val error = prefs.getString(Config.KEY_LAST_ERROR, "") ?: ""
        status.text = buildString {
            append("Проверка Steam и JSON каждые 5 минут, в том числе при выключенном ПК.\n\n")
            append("Последняя проверка: ${check.ifBlank { "ещё не было" }}\n")
            append("Последнее событие: ${last.ifBlank { "—" }}\n")
            if (error.isNotBlank()) append("Ошибка: $error\n")
        }
    }

    private fun style(button: Button, primary: Boolean = false) {
        button.isAllCaps = false
        button.textSize = 14f
        button.setTextColor(if (primary) Color.WHITE else color(TEXT))
        button.background = rounded(
            if (primary) color(ACCENT) else color(BUTTON),
            if (primary) null else color(BORDER),
        )
    }

    private fun rounded(fill: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f
            setColor(fill)
            if (stroke != null) setStroke(2, stroke)
        }

    private fun space(height: Int) = android.view.View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            height,
        )
    }

    private fun color(hex: String) = Color.parseColor(hex)

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private companion object {
        const val BG = "#161616"
        const val SURFACE = "#1A222B"
        const val TEXT = "#F3F4F7"
        const val MUTED = "#8B8B8B"
        const val ACCENT = "#50427F"
        const val BUTTON = "#22262D"
        const val FIELD = "#11161D"
        const val BORDER = "#39424D"
        const val OK = "#4CAF50"
    }
}
