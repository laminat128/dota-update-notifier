package com.example.dotanotify

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView

object PatchAbilityMedia {
    private val slug = Regex("[a-z0-9_]{1,90}")
    private data class Ability(val slug: String, val title: String, val description: String)

    fun addButton(container: LinearLayout, hero: String, ability: String, title: String = "") {
        if (!slug.matches(hero) || !slug.matches(ability)) return
        val context = container.context
        val palette = Theme.current(context)
        container.addView(Button(context).apply {
            isAllCaps = false
            text = if (hasBundledVideo(context, hero, ability)) words(context, "Видео способности", "Ability video", "Відео здібності")
                else words(context, "Официального ролика нет", "No official clip available", "Офіційного відео немає")
            setTextColor(palette.text)
            backgroundTintList = ColorStateList.valueOf(palette.button)
            setOnClickListener { show(context, hero, ability, title) }
        })
    }

    fun addHeroButton(container: LinearLayout, heroId: Int, heroSlug: String) {
        if (heroId <= 0 || !slug.matches(heroSlug)) return
        val context = container.context
        val palette = Theme.current(context)
        container.addView(Button(context).apply {
            isAllCaps = false
            text = words(context, "Все способности героя", "All hero abilities", "Усі здібності героя")
            setTextColor(palette.text)
            backgroundTintList = ColorStateList.valueOf(palette.button)
            setOnClickListener { showHero(context, heroId, heroSlug) }
        })
    }

    fun showHero(context: Context, heroId: Int, heroSlug: String) {
        if (heroId <= 0 || !slug.matches(heroSlug)) return
        val loading = android.app.AlertDialog.Builder(context)
            .setMessage(words(context, "Открываю встроенный список…", "Opening bundled ability list…", "Відкриваю вбудований список…"))
            .setNegativeButton(android.R.string.cancel, null).create()
        loading.show()
        val language = when (L10n.language(context)) {
            "ru" -> "russian"; "uk" -> "ukrainian"; else -> "english"
        }
        Thread {
            val data = runCatching { fetchAbilities(context.applicationContext, heroId, language) }.getOrNull()
            Handler(Looper.getMainLooper()).post {
                if (!loading.isShowing) return@post
                loading.dismiss()
                if (data.isNullOrEmpty()) {
                    Toast.makeText(context, words(context, "Список способностей недоступен",
                        "Ability list unavailable", "Список здібностей недоступний"), Toast.LENGTH_SHORT).show()
                } else {
                    showAbilities(context, heroSlug, data)
                }
            }
        }.start()
    }

    private fun showAbilities(context: Context, heroSlug: String, data: List<Ability>) {
        val theme = Theme.current(context)
        fun dp(n: Int) = (n * context.resources.displayMetrics.density).toInt()
        val list = ListView(context).apply {
            setBackgroundColor(theme.surface)
            adapter = object : BaseAdapter() {
                override fun getCount() = data.size
                override fun getItem(position: Int) = data[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
                    val ability = getItem(position)
                    return LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(13), dp(6), dp(13), dp(6))
                        addView(PatchNotesImages.thumbnail(context, ability.slug, false, theme.field),
                            LinearLayout.LayoutParams(dp(42), dp(42)))
                        addView(TextView(context).apply {
                            text = if (hasBundledVideo(context, heroSlug, ability.slug)) ability.title
                                else ability.title + "\n" + words(context, "Официального ролика нет", "No official clip available", "Офіційного відео немає")
                            textSize = 16f
                            setTextColor(theme.text)
                            setPadding(dp(12), 0, 0, 0)
                        })
                    }
                }
            }
        }
        val bounded = android.widget.FrameLayout(context).apply {
            addView(list, android.widget.FrameLayout.LayoutParams(-1, dp((data.size * 54).coerceIn(108, 310))))
        }
        val dialog = android.app.AlertDialog.Builder(context)
            .setTitle(words(context, "Способности героя", "Hero abilities", "Здібності героя"))
            .setView(bounded).setNegativeButton(android.R.string.cancel, null).create()
        list.setOnItemClickListener { _, _, index, _ ->
            dialog.dismiss()
            val ability = data[index]
            show(context, heroSlug, ability.slug, ability.title, ability.description)
        }
        dialog.show()
    }

    private fun fetchAbilities(context: Context, heroId: Int, language: String): List<Ability> {
        val abilities = OfflineHeroCatalog.hero(context, language, heroId)?.optJSONArray("abilities") ?: return emptyList()
        return (0 until abilities.length()).mapNotNull { i ->
            val entry = abilities.optJSONObject(i) ?: return@mapNotNull null
            val key = entry.optString("name")
            val title = entry.optString("name_loc")
            val description = entry.optString("desc_loc").take(2_000)
            if (!slug.matches(key) || title.isBlank()) null else Ability(key, title, description)
        }.distinctBy { it.slug }
    }

    fun hasBundledVideo(context: Context, hero: String, ability: String): Boolean =
        PatchAbilityStorage.bundled(context, hero, ability)

    fun showAbility(context: Context, hero: String, ability: String, title: String = "", description: String = "") {
        if (slug.matches(hero) && slug.matches(ability)) show(context, hero, ability, title, description)
    }

    private fun show(context: Context, hero: String, ability: String, title: String = "", description: String = "") {
        val theme = Theme.current(context)
        val popup = Dialog(context)
        popup.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (resources.displayMetrics.density * 12).toInt()
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(theme.surface)
        }
        if (title.isNotBlank()) layout.addView(TextView(context).apply {
            text = title
            textSize = 19f
            setTextColor(theme.text)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        if (description.isNotBlank()) layout.addView(TextView(context).apply {
            text = android.text.Html.fromHtml(description, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim()
            setTextColor(theme.muted)
            maxLines = 5
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextIsSelectable(true)
            setPadding(0, 0, 0, (resources.displayMetrics.density * 4).toInt())
        })
        val screenWidth = context.resources.displayMetrics.widthPixels
        val video = VideoView(context).also {
            it.setBackgroundColor(Color.BLACK)
            it.visibility = View.GONE
            layout.addView(it, LinearLayout.LayoutParams(-1, (screenWidth * .48).toInt()))
        }
        val status = TextView(context).apply {
            setTextColor(theme.text)

        }
        layout.addView(status)
        fun button(ru: String, en: String, uk: String, action: () -> Unit) =
            Button(context).apply {
                text = words(context, ru, en, uk)
                isAllCaps = false
                setTextColor(theme.text)
                backgroundTintList = ColorStateList.valueOf(theme.button)
                setOnClickListener { action() }
            }
        val handler = Handler(Looper.getMainLooper())
        val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        val isBundled = hasBundledVideo(context, hero, ability)
        fun available() = words(context, "Клип встроен · доступен офлайн",
            "Bundled · available offline", "Кліп вбудовано · доступний офлайн")
        fun unavailable() = words(context, "Официального ролика нет",
            "No official clip available", "Офіційного відео немає")
        status.text = if (isBundled) available() else unavailable()
        val controller = MediaController(context)
        video.setMediaController(controller)
        var autoplay: (() -> Unit)? = null
        if (isBundled) {
            lateinit var play: Button
            fun failed() {
                handler.removeCallbacksAndMessages(null)
                video.stopPlayback()
                video.visibility = View.GONE
                status.text = words(context, "Не удалось открыть встроенный клип.",
                    "Couldn’t open the bundled clip.", "Не вдалося відкрити вбудований кліп.")
                play.isEnabled = true
            }
            fun startPlayback() {
                if (cancelled.get() || !play.isEnabled) return
                play.isEnabled = false
                status.text = words(context, "Открываю встроенный клип…",
                    "Opening the bundled clip…", "Відкриваю вбудований кліп…")
                PatchAbilityStorage.prepareBundled(context.applicationContext, hero, ability, cancelled) { found ->
                    handler.post {
                        if (cancelled.get()) return@post
                        if (found == null) {
                            failed()
                            return@post
                        }
                        video.visibility = View.VISIBLE
                        video.setOnErrorListener { _, _, _ -> failed(); true }
                        video.setOnPreparedListener {
                            if (!cancelled.get()) {
                                handler.removeCallbacksAndMessages(null)
                                status.text = available()
                                video.setBackgroundColor(Color.TRANSPARENT)
                                video.start()
                            }
                        }
                        video.setOnCompletionListener { if (!cancelled.get()) play.isEnabled = true }
                        handler.postDelayed({ if (!cancelled.get()) failed() }, 12_000)
                        try { video.setVideoURI(Uri.fromFile(found)) } catch (_: RuntimeException) { failed() }
                    }
                }
            }
            play = button("Повторить", "Replay", "Повторити", ::startPlayback)
            layout.addView(play)
            autoplay = ::startPlayback
        }
        layout.addView(button("Закрыть", "Close", "Закрити") { popup.dismiss() })
        popup.setContentView(android.widget.ScrollView(context).apply { addView(layout) })
        popup.setOnDismissListener {
            cancelled.set(true)
            handler.removeCallbacksAndMessages(null)
            controller.hide()
            video.stopPlayback()
        }
        popup.show()
        popup.window?.setLayout((screenWidth * .91).toInt(), -2)
        autoplay?.invoke()
    }

    private fun words(context: Context, ru: String, en: String, uk: String) =
        when (L10n.language(context)) { "en" -> en; "uk" -> uk; else -> ru }
}
