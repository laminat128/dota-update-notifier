package com.example.dotanotify

object Config {
    const val JOB_ID = 1001
    const val ALARM_ID = 1002
    const val CHECK_INTERVAL_MS = 8 * 60 * 1000L
    const val PREFS_NAME = "dota_notify"
    const val KEY_URL = "events_url"
    const val KEY_INITIALIZED = "initialized"
    const val KEY_LAST_ID = "last_event_id"
    const val KEY_SEEN_IDS = "seen_event_ids"
    const val KEY_DIRECT_STATE = "direct_state"
    const val KEY_LAST_CHECK = "last_check"
    const val KEY_LAST_CHECK_MS = "last_check_ms"
    const val KEY_BATTERY_ASKED = "battery_asked"
    const val KEY_BACKGROUND_SERVICE = "background_service"
    const val KEY_PATCHES_ONLY = "patches_only"
    const val KEY_LATEST_PATCH = "latest_patch_card"
    const val KEY_BUILD_WITHOUT_NOTES_TIME = "build_without_notes_time"
    const val KEY_BUILD_WITHOUT_NOTES = "build_without_notes"
    const val KEY_LAST_SUCCESS = "last_success"
    const val KEY_LAST_CHECK_REASON = "last_check_reason"
    const val KEY_BACKGROUND_LAST_CHECK = "background_last_check"
    const val KEY_BACKGROUND_LAST_SUCCESS = "background_last_success"
    const val KEY_BACKGROUND_REASON = "background_check_reason"
    const val KEY_LAST_ERROR = "last_error"
    const val KEY_CHECK_WARNING = "last_check_warning"
    const val KEY_CHECK_COUNT = "last_check_event_count"
    const val KEY_LAST_TITLE = "last_title"
    const val KEY_LAST_DETAILS = "last_details"
    const val KEY_HISTORY = "event_history"
    const val KEY_LANGUAGE = "language"
    const val KEY_THEME = "theme"
    const val CHANNEL_ID = "dota_updates"
    const val BACKGROUND_CHANNEL_ID = "dota_background"
    const val BACKGROUND_NOTIFICATION_ID = 2001
    const val PATCHES_URL = "https://www.dota2.com/patches"
    const val BUILD_URL = "https://api.steamcmd.net/v1/info/570"
    const val NEWS_URL =
        "https://api.steampowered.com/ISteamNews/GetNewsForApp/v2/" +
            "?appid=570&count=50&maxlength=4000&format=json"
}
