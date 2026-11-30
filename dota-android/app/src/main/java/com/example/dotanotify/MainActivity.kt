package com.example.dotanotify

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var palette: Palette
    private lateinit var status: TextView
    private lateinit var lastEvent: TextView
    private lateinit var urlButton: Button
    private lateinit var urlCheck: TextView
    private val executor = Executors.newSingleThreadExecutor()
    private var appliedLang: String = ""
    private var appliedThemeLight: Boolean = false
    private var versionTapCount = 0
    private var versionTapLast = 0L
    private var easterEggPlayer: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Theme.current(this)
        appliedLang = L10n.language(this)
        appliedThemeLight = Theme.isLight(this)
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val currentUrl = prefs.getString(Config.KEY_URL, BuildConfig.EVENTS_URL) ?: BuildConfig.EVENTS_URL

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = palette.bg
            window.navigationBarColor = palette.surface
        }
        window.setBackgroundDrawable(ColorDrawable(palette.bg))

        val margin = dp(24)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            setPadding(margin, dp(24), margin, dp(80))
        }

        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = L10n.t(this@MainActivity, "updates")
                textSize = 22f
                setTextColor(palette.text)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(Button(this@MainActivity).apply {
                text = "⚙"
                textSize = 22f
                isAllCaps = false
                setTextColor(palette.text)
                background = rounded(palette.field, palette.border)
                setPadding(0, 0, 0, 0)
                minWidth = dp(48)
                minHeight = dp(48)
                setOnClickListener {
                    startActivityForResult(Intent(this@MainActivity, SettingsActivity::class.java), 200)
                }
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(12) }
            })
        })
        content.addView(space(24))

        status = TextView(this).apply {
            textSize = 15f
            setTextColor(palette.text)
            setPadding(0, 0, 0, dp(12))
        }
        content.addView(status)

        lastEvent = TextView(this).apply {
            textSize = 15f
            setTextColor(palette.text)
            setPadding(0, 0, 0, dp(20))
        }
        content.addView(lastEvent)

        urlButton = Button(this).apply {
            text = L10n.t(this@MainActivity, "url_button")
            textSize = 14f
            isAllCaps = false
            setTextColor(palette.text)
            background = rounded(palette.field, palette.border)
            setOnClickListener { showUrlDialog(currentUrl()) }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        urlCheck = TextView(this).apply {
            text = "✓"
            textSize = 22f
            setTextColor(palette.ok)
            setPadding(dp(8), 0, 0, 0)
            visibility = View.GONE
        }
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(urlButton)
            addView(urlCheck)
        })

        content.addView(space(16))

        content.addView(Button(this).apply {
            text = L10n.t(this@MainActivity, "check_now")
            style(this, primary = true)
            setOnClickListener {
                executor.execute {
                    val result = DotaChecker.check(this@MainActivity)
                    runOnUiThread {
                        refreshStatus()
                        val message = when {
                            result.error != null -> result.error
                            result.count > 0 -> "${L10n.t(this@MainActivity, "new_events")}: ${result.count}"
                            else -> L10n.t(this@MainActivity, "no_updates")
                        }
                        toast(message)
                    }
                }
            }
        })
        content.addView(space(12))

        content.addView(Button(this).apply {
            text = L10n.t(this@MainActivity, "history")
            style(this)
            setOnClickListener { startActivity(Intent(this@MainActivity, HistoryActivity::class.java)) }
        })
        content.addView(space(12))

        content.addView(Button(this).apply {
            text = L10n.t(this@MainActivity, "test_notification")
            style(this)
            setOnClickListener {
                Notifications.test(this@MainActivity)
                toast(L10n.t(this@MainActivity, "notification_sent"))
            }
        })

        content.addView(space(12))

        content.addView(Button(this).apply {
            text = L10n.t(this@MainActivity, "open_patches")
            style(this)
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Config.PATCHES_URL)))
            }
        })

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            content.addView(space(12))
            content.addView(Button(this).apply {
                text = L10n.t(this@MainActivity, "allow_notifications")
                style(this)
                setOnClickListener {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
                }
            })
        }

        if (!DotaScheduler.isIgnoringBatteryOptimizations(this)) {
            content.addView(space(12))
            content.addView(Button(this).apply {
                text = L10n.t(this@MainActivity, "battery")
                style(this)
                setOnClickListener { DotaScheduler.requestIgnoreBatteryOptimizations(this@MainActivity) }
            })
        }

        val scroller = ScrollView(this).apply {
            setBackgroundColor(palette.bg)
            addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(palette.bg)
            addView(scroller, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ))
            addView(TextView(this@MainActivity).apply {
                text = "v${BuildConfig.VERSION_NAME}"
                textSize = 12f
                setTextColor(palette.muted)
                setOnClickListener { onVersionTap() }
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END,
            ).apply { setMargins(0, 0, dp(16), dp(12)) })
        }
        setContentView(root)

        Notifications.ensureChannel(this)
        DotaScheduler.schedule(this)
        DotaScheduler.startBackgroundService(this)
        maybeAskBackgroundWork()
        refreshStatus()
        validateUrl(currentUrl)
        executor.execute {
            DotaChecker.check(this)
            runOnUiThread { refreshStatus() }
        }
    }

    override fun onResume() {
        super.onResume()
        val lang = L10n.language(this)
        val light = Theme.isLight(this)
        if (lang != appliedLang || light != appliedThemeLight) {
            recreate()
            return
        }
        refreshStatus()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 200) recreate()
    }

    private fun showUrlDialog(current: String) {
        val input = EditText(this).apply {
            setText(current)
            setSelection(text.length)
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            setHint("https://...")
            setPadding(24, 20, 24, 20)
            textSize = 14f
            background = rounded(palette.field, palette.border)
        }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(L10n.t(this, "url_dialog_title"))
            .setMessage(L10n.t(this, "url_dialog_message"))
            .setView(input)
            .setPositiveButton(L10n.t(this, "save")) { _, _ ->
                val value = input.text.toString().trim()
                if (value.isBlank()) {
                    toast(L10n.t(this, "url_empty"))
                } else {
                    getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
                        .edit().putString(Config.KEY_URL, value).apply()
                    validateUrl(value) { ok ->
                        toast(if (ok) L10n.t(this, "url_ok") else L10n.t(this, "url_bad"))
                    }
                }
            }
            .setNegativeButton(L10n.t(this, "cancel"), null)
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

    /**
     * Один раз при первом запуске просим исключить приложение из оптимизации
     * батареи. Без этого Android и особенно прошивки Xiaomi/Samsung/Huawei
     * могут вообще не запускать фоновые проверки, пока приложение открыто.
     */
    private fun maybeAskBackgroundWork() {
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        if (prefs.getBoolean(Config.KEY_BATTERY_ASKED, false)) return
        if (DotaScheduler.isIgnoringBatteryOptimizations(this)) return
        prefs.edit().putBoolean(Config.KEY_BATTERY_ASKED, true).apply()
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(L10n.t(this, "battery_title"))
            .setMessage(L10n.t(this, "battery_message"))
            .setPositiveButton(L10n.t(this, "allow")) { _, _ ->
                DotaScheduler.requestIgnoreBatteryOptimizations(this)
            }
            .setNegativeButton(L10n.t(this, "later"), null)
            .show()
    }

    private fun refreshStatus() {
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val check = prefs.getString(Config.KEY_LAST_CHECK, "") ?: ""
        val last = L10n.localizeStored(this, prefs.getString(Config.KEY_LAST_TITLE, "") ?: "")
        val details = L10n.localizeStored(this, prefs.getString(Config.KEY_LAST_DETAILS, "") ?: "")
        val error = prefs.getString(Config.KEY_LAST_ERROR, "") ?: ""
        val localizedError = L10n.localizeStored(this, error)
        status.text = buildString {
            append(L10n.t(this@MainActivity, "check_line")).append("\n\n")
            append("${L10n.t(this@MainActivity, "last_check")}: ").append(check.ifBlank { L10n.t(this@MainActivity, "never") }).append("\n")
            if (!DotaScheduler.isIgnoringBatteryOptimizations(this@MainActivity)) {
                append("⚠ ").append(L10n.t(this@MainActivity, "background_warning")).append("\n")
            }
            if (localizedError.isNotBlank() && localizedError != last) append("$localizedError\n")
        }
        val value = last.ifBlank { "—" }
        val clientUpdate = isClientUpdate(value)
        val spannable = SpannableStringBuilder()
        val titleText = "${L10n.t(this, "last_event")}: $value"
        spannable.append(titleText)
        if (clientUpdate) {
            spannable.setSpan(
                ForegroundColorSpan(palette.gold),
                titleText.length - value.length,
                titleText.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        if (details.isNotBlank()) {
            spannable.append("\n")
            val start = spannable.length
            spannable.append(details)
            spannable.setSpan(
                ForegroundColorSpan(if (clientUpdate) palette.gold else palette.muted),
                start,
                spannable.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        lastEvent.text = spannable
    }

    private fun isClientUpdate(title: String): Boolean =
        Regex("(Обновл[её]н клиент|client updated|оновлено)", RegexOption.IGNORE_CASE).containsMatchIn(title)

    private fun style(button: Button, primary: Boolean = false) {
        button.isAllCaps = false
        button.textSize = 14f
        button.setTextColor(if (primary) Color.WHITE else palette.text)
        button.background = rounded(
            if (primary) palette.accent else palette.button,
            if (primary) null else palette.border,
        )
    }

    private fun rounded(fill: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(dp(2), stroke)
        }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(height),
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun onVersionTap() {
        val now = System.currentTimeMillis()
        if (now - versionTapLast > 1200) versionTapCount = 0
        versionTapLast = now
        versionTapCount++
        if (versionTapCount >= 3) {
            versionTapCount = 0
            playEasterEgg()
        }
    }

    private fun playEasterEgg() {
        try {
            easterEggPlayer?.release()
            easterEggPlayer = null
            val player = MediaPlayer.create(this, R.raw.bababooey) ?: return
            easterEggPlayer = player
            player.setOnCompletionListener {
                it.release()
                if (easterEggPlayer === it) easterEggPlayer = null
            }
            player.start()
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        easterEggPlayer?.release()
        easterEggPlayer = null
        executor.shutdownNow()
        super.onDestroy()
    }
}
