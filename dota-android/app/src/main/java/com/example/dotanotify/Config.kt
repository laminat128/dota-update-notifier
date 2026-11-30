package com.example.dotanotify

object Config {
    const val JOB_ID = 1001
    const val CHECK_INTERVAL_MS = 5 * 60 * 1000L
    const val PREFS_NAME = "dota_notify"
    const val KEY_URL = "events_url"
    const val KEY_LAST_ID = "last_event_id"
    const val KEY_SEEN_IDS = "seen_event_ids"
    const val KEY_LAST_CHECK = "last_check"
    const val KEY_LAST_ERROR = "last_error"
    const val KEY_LAST_TITLE = "last_title"
    const val CHANNEL_ID = "dota_updates"
    const val PATCHES_URL = "https://www.dota2.com/patches"
}
