package com.example.dotanotify

import android.app.Activity
import android.os.Bundle
import android.text.format.Formatter
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.DateFormat
import java.util.Date

class ReleaseBranchesActivity : MotionActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = Theme.current(this)
        fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
        fun t(ru: String, en: String, uk: String) = rText(this, ru, en, uk)
        val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, L10n.locale(this))
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(p.bg)
            setPadding(dp(20), dp(20), dp(20), dp(28))
        }
        fun line(value: String, heading: Boolean = false) {
            root.addView(TextView(this).apply {
                text = value
                textSize = if (heading) 18f else 14f
                setTextColor(if (heading) p.text else p.muted)
                setPadding(0, dp(if (heading) 15 else 3), 0, dp(if (heading) 5 else 3))
            })
        }
        root.addView(Button(this).apply {
            text = t("Назад", "Back", "Назад")
            setTextColor(p.text)
            background = ButtonFx.background(this@ReleaseBranchesActivity, p.button, p.border, dp(10).toFloat())
            setOnClickListener { finish() }
        })
        line(t("Ветки и депо Steam", "Steam branches and depots", "Гілки й депо Steam"), true)
        val state = SteamBranchMonitor.status(this)
        state.lastSuccessfulFetchAtMillis?.let { time ->
            line(t("Последние доступные данные", "Last available data", "Останні доступні дані") + ": " + date.format(Date(time)))
        }
        if (state.latestFetchSucceeded == false) {
            line(t("Свежая проверка не удалась. Показаны сохранённые данные, если они есть.",
                "Refresh failed. Showing cached data if available.", "Оновити не вдалося. Показано збережені дані, якщо вони є."))
        }
        val branches = SteamBranchMonitor.branches(this)
        if (branches.isEmpty()) {
            line(t("Данных пока нет. Нажмите «Проверить сейчас» на главной.",
                "No data yet. Use Check now on Home.", "Даних поки немає. Натисніть «Перевірити зараз» на головній."))
        } else if (branches.none { it.name != SteamBranchMonitor.PUBLIC }) {
            line(t("В доступных метаданных нет тестовых веток. Закрытые ветки приложение не видит.",
                "The available metadata lists no test branches. Private branches are not visible.",
                "У доступних метаданих немає тестових гілок. Приватні гілки не видно."))
        }
        branches.forEach { branch ->
            line("${branch.name} · ${branch.buildId}", true)
            branch.builtAtEpochSeconds?.let { line(date.format(Date(it * 1_000L))) }
            branch.depots.forEach { depot ->
                val sizes = buildList {
                    depot.sizeBytes?.let { add(t("на диске", "on disk", "на диску") + " " + Formatter.formatFileSize(this@ReleaseBranchesActivity, it)) }
                    depot.downloadBytes?.let { add(t("полная загрузка", "full download", "повне завантаження") + " " + Formatter.formatFileSize(this@ReleaseBranchesActivity, it)) }
                }
                line("${t("Депо", "Depot", "Депо")} ${depot.id}: ${depot.manifestId}" + sizes.joinToString(", ", if (sizes.isEmpty()) "" else " · "))
            }
        }
        val changes = SteamBranchMonitor.history(this)
        line(t("История наблюдений", "Observed changes", "Історія спостережень"), true)
        if (changes.isEmpty()) line(t("Изменения пока не наблюдались.", "No changes observed yet.", "Змін поки не спостерігали."))
        changes.take(30).forEach { change ->
            line("${date.format(Date(change.observedAtMillis))} · ${change.branch} · ${change.previousBuildId.ifBlank { "—" }} → ${change.buildId}")
            if (change.changedDepotIds.isNotEmpty()) line(t("Изменившиеся депо", "Changed depots", "Змінені депо") + ": " + change.changedDepotIds.joinToString())
        }
        line(t("Размер депо не равен размеру обновления. Список файлов и размер дельты не публикуются для каждой сборки.",
            "Depot size is not update size. File lists and delta sizes are not published for every build.",
            "Розмір депо не дорівнює розміру оновлення. Списки файлів і розміри дельт не публікуються для кожної збірки."))
        setContentView(ScrollView(this).apply {
            addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        ButtonFx.setup(root)
    }
}
