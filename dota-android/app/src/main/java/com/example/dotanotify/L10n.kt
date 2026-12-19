package com.example.dotanotify

import android.content.Context
import java.util.Locale

object L10n {
    fun language(context: Context): String {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(Config.KEY_LANGUAGE, "ru") ?: "ru"
    }

    fun setLanguage(context: Context, value: String) {
        context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(Config.KEY_LANGUAGE, value).apply()
    }

    fun locale(context: Context): Locale = when (language(context)) {
        "en" -> Locale.ENGLISH
        "uk" -> Locale("uk", "UA")
        else -> Locale("ru", "RU")
    }

    fun t(context: Context, key: String, vararg args: Any): String {
        val template = words(language(context))[key] ?: words("ru")[key] ?: key
        return if (args.isEmpty()) template else String.format(locale(context), template, *args)
    }

    fun isClientUpdateTitle(text: String): Boolean =
        listOfNotNull(RU["client_updated"], EN["client_updated"], UK["client_updated"])
            .any { it.isNotBlank() && text.contains(it) }

    fun isDetailedUpdateText(text: String): Boolean {
        val templates = listOfNotNull(
            RU["client_updated_details"], RU["client_updated_new_details"],
            EN["client_updated_details"], EN["client_updated_new_details"],
            UK["client_updated_details"], UK["client_updated_new_details"],
        )
        return templates.any { template ->
            val prefix = template.substringBefore('%').trim()
            prefix.isNotBlank() && text.startsWith(prefix)
        }
    }

    fun localizeStored(context: Context, text: String): String {
        var out = text
        val keys = listOf("no_updates", "check_error", "no_internet", "client_updated", "new_build",
            "check_partial", "check_partial_network", "check_connection_failed", "check_sources_failed")
        for (key in keys) {
            val target = t(context, key)
            for (value in allValues(key)) {
                if (value.isNotBlank() && out.contains(value)) out = out.replace(value, target)
            }
        }
        return out
    }

    private fun allValues(key: String): List<String> =
        listOfNotNull(RU[key], EN[key], UK[key]).distinct()

    private fun words(lang: String): Map<String, String> = when (lang) {
        "en" -> EN
        "uk" -> UK
        else -> RU
    }

    private val RU = mapOf(
        "notification_filter" to "Уведомления об обновлениях",
        "notify_all" to "Все события",
        "notify_patches_only" to "Только патчи",
        "notify_history_note" to "Остальные события по-прежнему сохраняются в истории.",
        "last_success_check" to "Последняя успешная проверка",
        "background_last_attempt" to "Последняя попытка в фоне",
        "background_last_success" to "Последняя успешная фоновая проверка",
        "latest_check_issue" to "Проблема последней проверки",
        "background_check_issue" to "Проблема фоновой проверки",
        "check_partial_network" to "Не удалось подключиться к части источников обновлений.",
        "check_partial" to "Часть источников не ответила или не вернула данные.",
        "check_connection_failed" to "Не удалось подключиться к источникам обновлений.",
        "check_sources_failed" to "Источники не вернули данные об обновлениях.",
        "patch_card_heading" to "Последний опубликованный патч",
        "patch_card_empty" to "Пока нет данных о патче",
        "patch_card_open" to "Открыть этот патчноут",
        "patch_browser_missing" to "Не найден браузер для ссылки.",
        "build_only" to "Сборка %s: отдельные патчноуты пока не найдены.",
        "build_only_unknown" to "Новая сборка: отдельные патчноуты пока не найдены.",
        "updates" to "DotaUpdater",
        "check_line" to "Проверка Steam и JSON каждые 8 минут, в том числе при выключенном ПК.",
        "last_check" to "Последняя проверка",
        "never" to "ещё не было",
        "last_event" to "Последнее событие",
        "no_updates" to "Обновлений нет",
        "check_error" to "Ошибка проверки",
        "no_internet" to "Нет подключения к сети",
        "error_prefix" to "Ошибка",
        "url_button" to "Адрес JSON",
        "check_now" to "Проверить сейчас",
        "history" to "История событий",
        "test_notification" to "Тестовое уведомление",
        "open_patches" to "Открыть патчноуты",
        "allow_notifications" to "Разрешить уведомления",
        "battery" to "Разрешить работу в фоне",
        "battery_title" to "Фоновые проверки",
        "battery_message" to "Чтобы проверять обновления при закрытом приложении, разрешите DotaUpdater работу в фоне. Нажмите «Разрешить» и подтвердите в системном окне. На некоторых телефонах (Xiaomi, Samsung, Huawei) дополнительно включите автозапуск и снимите ограничения батареи.",
        "allow" to "Разрешить",
        "later" to "Позже",
        "background_warning" to "Фоновые проверки ограничены. Разрешите работу в фоне.",
        "history_title" to "История",
        "history_empty" to "История пуста",
        "back" to "Назад",
        "close" to "Закрыть",
        "settings" to "Настройки",
        "language" to "Язык",
        "theme" to "Тема",
        "lang_ru" to "Русский",
        "lang_en" to "English",
        "lang_uk" to "Українська",
        "theme_dark" to "Тёмная",
        "theme_light" to "Светлая",
        "saved" to "Настройки сохранены",
        "privacy" to "Политика конфиденциальности",
        "license" to "Лицензия",
        "url_dialog_title" to "Смените адрес",
        "url_dialog_message" to "Вставьте ссылку на dota-events.json",
        "save" to "Сохранить",
        "cancel" to "Отмена",
        "url_empty" to "Адрес не может быть пустым",
        "url_ok" to "Адрес сохранён и проверен",
        "url_bad" to "Адрес сохранён, но не отвечает",
        "new_events" to "Новых событий",
        "notification_sent" to "Уведомление отправлено",
        "channel_name" to "DotaUpdater",
        "channel_description" to "Новые патчи и обновления клиента Dota 2",
        "test_title" to "Тестовое уведомление",
        "test_text" to "Так будет выглядеть уведомление о новом патче Dota 2.",
        "open_details" to "Нажмите, чтобы открыть подробности",
        "client_updated" to "Обновлён клиент Dota 2",
        "client_updated_details" to "Что обновилось: сборка %1\$s → %2\$s, ветка %3\$s, собрана %4\$s.",
        "client_updated_new_details" to "Что обновилось: новая сборка %1\$s, ветка %2\$s, собрана %3\$s.",
        "new_build" to "Новая сборка",
        "unknown_date" to "дата неизвестна",
        "event_updated" to "Обновлён ивент",
        "patch_updated" to "Обновлён патч",
        "news_updated" to "Обновлена новость",
        "new_news" to "Новая запись в новостях Dota 2.",
        "background_section" to "Фоновая проверка",
        "background_on" to "Постоянная проверка включена",
        "background_off" to "Постоянная проверка выключена",
        "background_enable" to "Включить постоянную проверку",
        "background_disable" to "Выключить постоянную проверку",
        "background_note" to "В постоянном режиме в шторке висит уведомление — так Android не останавливает проверки. Расход батареи немного выше.",
        "background_channel_name" to "Фоновые проверки",
        "background_channel_description" to "Постоянная проверка обновлений Dota 2",
        "background_notification_title" to "DotaUpdater работает в фоне",
        "background_notification_text" to "Проверки обновлений Dota 2 включены. Нажмите, чтобы открыть.",
    )

    private val EN = mapOf(
        "notification_filter" to "Update notifications",
        "notify_all" to "All events",
        "notify_patches_only" to "Patches only",
        "notify_history_note" to "Other events still appear in history.",
        "last_success_check" to "Last successful check",
        "background_last_attempt" to "Last background attempt",
        "background_last_success" to "Last successful background check",
        "latest_check_issue" to "Latest check issue",
        "background_check_issue" to "Background check issue",
        "check_partial_network" to "Could not connect to some update sources.",
        "check_partial" to "Some update sources did not respond or did not return data.",
        "check_connection_failed" to "Could not connect to the update sources.",
        "check_sources_failed" to "Update sources did not return update data.",
        "patch_card_heading" to "Latest published patch",
        "patch_card_empty" to "No patch information yet",
        "patch_card_open" to "Open these patch notes",
        "patch_browser_missing" to "No browser found for this link.",
        "build_only" to "Build %s: no separate patch notes found yet.",
        "build_only_unknown" to "New build: no separate patch notes found yet.",
        "updates" to "DotaUpdater",
        "check_line" to "Steam and JSON are checked every 8 minutes, even when your PC is off.",
        "last_check" to "Last check",
        "never" to "not yet",
        "last_event" to "Last event",
        "no_updates" to "No updates",
        "check_error" to "Check failed",
        "no_internet" to "No network connection",
        "error_prefix" to "Error",
        "url_button" to "JSON URL",
        "check_now" to "Check now",
        "history" to "Event history",
        "test_notification" to "Test notification",
        "open_patches" to "Open patch notes",
        "allow_notifications" to "Allow notifications",
        "battery" to "Allow background work",
        "battery_title" to "Background checks",
        "battery_message" to "To check for updates while the app is closed, allow DotaUpdater to work in the background. Tap Allow and confirm in the system dialog. On some phones (Xiaomi, Samsung, Huawei) also enable autostart and remove battery restrictions.",
        "allow" to "Allow",
        "later" to "Later",
        "background_warning" to "Background checks are limited. Allow background work.",
        "history_title" to "History",
        "history_empty" to "History is empty",
        "back" to "Back",
        "close" to "Close",
        "settings" to "Settings",
        "language" to "Language",
        "theme" to "Theme",
        "lang_ru" to "Russian",
        "lang_en" to "English",
        "lang_uk" to "Ukrainian",
        "theme_dark" to "Dark",
        "theme_light" to "Light",
        "saved" to "Settings saved",
        "privacy" to "Privacy Policy",
        "license" to "License",
        "url_dialog_title" to "Change address",
        "url_dialog_message" to "Paste a link to dota-events.json",
        "save" to "Save",
        "cancel" to "Cancel",
        "url_empty" to "Address cannot be empty",
        "url_ok" to "Address saved and verified",
        "url_bad" to "Address saved, but not responding",
        "new_events" to "New events",
        "notification_sent" to "Notification sent",
        "channel_name" to "DotaUpdater",
        "channel_description" to "New patches and client updates for Dota 2",
        "test_title" to "Test notification",
        "test_text" to "This is how a new Dota 2 patch notification looks.",
        "open_details" to "Tap to open details",
        "client_updated" to "Dota 2 client updated",
        "client_updated_details" to "What changed: build %1\$s → %2\$s, branch %3\$s, built %4\$s.",
        "client_updated_new_details" to "What changed: new build %1\$s, branch %2\$s, built %3\$s.",
        "new_build" to "New build",
        "unknown_date" to "date unknown",
        "event_updated" to "Updated event",
        "patch_updated" to "Updated patch",
        "news_updated" to "Updated news",
        "new_news" to "New Dota 2 news post.",
        "background_section" to "Background checks",
        "background_on" to "Persistent checks are on",
        "background_off" to "Persistent checks are off",
        "background_enable" to "Enable persistent checks",
        "background_disable" to "Disable persistent checks",
        "background_note" to "In persistent mode a notification stays in the shade so Android does not stop checks. Battery use is slightly higher.",
        "background_channel_name" to "Background checks",
        "background_channel_description" to "Persistent Dota 2 update checks",
        "background_notification_title" to "DotaUpdater is running in background",
        "background_notification_text" to "Dota 2 update checks are enabled. Tap to open.",
    )

    private val UK = mapOf(
        "notification_filter" to "Сповіщення про оновлення",
        "notify_all" to "Усі події",
        "notify_patches_only" to "Лише патчі",
        "notify_history_note" to "Інші події й далі зберігаються в історії.",
        "last_success_check" to "Остання успішна перевірка",
        "background_last_attempt" to "Остання спроба у фоновому режимі",
        "background_last_success" to "Остання успішна фонова перевірка",
        "latest_check_issue" to "Проблема останньої перевірки",
        "background_check_issue" to "Проблема фонової перевірки",
        "check_partial_network" to "Не вдалося підключитися до частини джерел оновлень.",
        "check_partial" to "Частина джерел не відповіла або не повернула даних.",
        "check_connection_failed" to "Не вдалося підключитися до джерел оновлень.",
        "check_sources_failed" to "Джерела не повернули даних про оновлення.",
        "patch_card_heading" to "Останній опублікований патч",
        "patch_card_empty" to "Поки немає даних про патч",
        "patch_card_open" to "Відкрити опис цього патча",
        "patch_browser_missing" to "Не знайдено браузер для посилання.",
        "build_only" to "Збірка %s: окремого опису патча ще не знайдено.",
        "build_only_unknown" to "Нова збірка: окремого опису патча ще не знайдено.",
        "updates" to "DotaUpdater",
        "check_line" to "Перевірка Steam і JSON кожні 8 хвилин, навіть коли ПК вимкнено.",
        "last_check" to "Остання перевірка",
        "never" to "ще не було",
        "last_event" to "Остання подія",
        "no_updates" to "Оновлень немає",
        "check_error" to "Помилка перевірки",
        "no_internet" to "Немає підключення до мережі",
        "error_prefix" to "Помилка",
        "url_button" to "Адреса JSON",
        "check_now" to "Перевірити зараз",
        "history" to "Історія подій",
        "test_notification" to "Тестове сповіщення",
        "open_patches" to "Відкрити патчноути",
        "allow_notifications" to "Дозволити сповіщення",
        "battery" to "Дозволити роботу у фоні",
        "battery_title" to "Фонові перевірки",
        "battery_message" to "Щоб перевіряти оновлення, коли застосунок закрито, дозвольте DotaUpdater працювати у фоні. Натисніть «Дозволити» й підтвердьте в системному вікні. На деяких телефонах (Xiaomi, Samsung, Huawei) додатково увімкніть автозапуск і зніміть обмеження батареї.",
        "allow" to "Дозволити",
        "later" to "Пізніше",
        "background_warning" to "Фонові перевірки обмежено. Дозвольте роботу у фоні.",
        "history_title" to "Історія",
        "history_empty" to "Історія порожня",
        "back" to "Назад",
        "close" to "Закрити",
        "settings" to "Налаштування",
        "language" to "Мова",
        "theme" to "Тема",
        "lang_ru" to "Російська",
        "lang_en" to "Англійська",
        "lang_uk" to "Українська",
        "theme_dark" to "Темна",
        "theme_light" to "Світла",
        "saved" to "Налаштування збережено",
        "privacy" to "Політика конфіденційності",
        "license" to "Ліцензія",
        "url_dialog_title" to "Змінити адресу",
        "url_dialog_message" to "Вставте посилання на dota-events.json",
        "save" to "Зберегти",
        "cancel" to "Скасувати",
        "url_empty" to "Адреса не може бути порожньою",
        "url_ok" to "Адресу збережено та перевірено",
        "url_bad" to "Адресу збережено, але вона не відповідає",
        "new_events" to "Нових подій",
        "notification_sent" to "Сповіщення надіслано",
        "channel_name" to "DotaUpdater",
        "channel_description" to "Нові патчі та оновлення клієнта Dota 2",
        "test_title" to "Тестове сповіщення",
        "test_text" to "Так виглядатиме сповіщення про новий патч Dota 2.",
        "open_details" to "Натисніть, щоб відкрити деталі",
        "client_updated" to "Клієнт Dota 2 оновлено",
        "client_updated_details" to "Що оновилося: збірка %1\$s → %2\$s, гілка %3\$s, зібрана %4\$s.",
        "client_updated_new_details" to "Що оновилося: нова збірка %1\$s, гілка %2\$s, зібрана %3\$s.",
        "new_build" to "Нова збірка",
        "unknown_date" to "дата невідома",
        "event_updated" to "Оновлено подію",
        "patch_updated" to "Оновлено патч",
        "news_updated" to "Оновлено новину",
        "new_news" to "Новий запис у новинах Dota 2.",
        "background_section" to "Фонова перевірка",
        "background_on" to "Постійну перевірку увімкнено",
        "background_off" to "Постійну перевірку вимкнено",
        "background_enable" to "Увімкнути постійну перевірку",
        "background_disable" to "Вимкнути постійну перевірку",
        "background_note" to "У постійному режимі в шторці висить сповіщення — так Android не зупиняє перевірки. Витрата батареї трохи вища.",
        "background_channel_name" to "Фонові перевірки",
        "background_channel_description" to "Постійна перевірка оновлень Dota 2",
        "background_notification_title" to "DotaUpdater працює у фоні",
        "background_notification_text" to "Перевірки оновлень Dota 2 увімкнено. Натисніть, щоб відкрити.",
    )
}
