package com.example.dotanotify.legacy

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var urlField: EditText
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)

        val margin = 48
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(margin, 48, margin, 48)
        }

        root.addView(TextView(this).apply {
            text = "Обновления Dota 2"
            textSize = 22f
            setPadding(0, 0, 0, 32)
        })

        status = TextView(this).apply {
            textSize = 15f
            setPadding(0, 0, 0, 32)
        }
        root.addView(status)

        root.addView(TextView(this).apply {
            text = "Адрес JSON (при желании замените)"
            textSize = 13f
        })
        urlField = EditText(this).apply {
            setText(prefs.getString(Config.KEY_URL, BuildConfig.EVENTS_URL))
        }
        root.addView(urlField)

        root.addView(Button(this).apply {
            text = "Сохранить адрес"
            setOnClickListener {
                val value = urlField.text.toString().trim()
                if (value.isBlank()) {
                    toast("Адрес не может быть пустым")
                } else {
                    prefs.edit().putString(Config.KEY_URL, value).apply()
                    toast("Адрес сохранён")
                }
            }
        })

        root.addView(Button(this).apply {
            text = "Проверить сейчас"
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
        })

        root.addView(Button(this).apply {
            text = "Тестовое уведомление"
            setOnClickListener {
                Notifications.test(this@MainActivity)
                toast("Уведомление отправлено")
            }
        })

        root.addView(Button(this).apply {
            text = "Открыть патчноуты"
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Config.PATCHES_URL)))
            }
        })

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            root.addView(Button(this).apply {
                text = "Разрешить уведомления"
                setOnClickListener {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
                }
            })
        }

        setContentView(ScrollView(this).apply {
            addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })

        Notifications.ensureChannel(this)
        DotaScheduler.schedule(this)
        refreshStatus()
        executor.execute {
            DotaChecker.check(this)
            runOnUiThread { refreshStatus() }
        }
    }

    private fun refreshStatus() {
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val check = prefs.getString(Config.KEY_LAST_CHECK, "") ?: ""
        val last = prefs.getString(Config.KEY_LAST_TITLE, "") ?: ""
        val error = prefs.getString(Config.KEY_LAST_ERROR, "") ?: ""
        status.text = buildString {
            append("Проверка каждые 15 минут, в том числе при выключенном ПК.\n\n")
            append("Последняя проверка: ${check.ifBlank { "ещё не было" }}\n")
            append("Последнее событие: ${last.ifBlank { "—" }}\n")
            if (error.isNotBlank()) append("Ошибка: $error\n")
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
