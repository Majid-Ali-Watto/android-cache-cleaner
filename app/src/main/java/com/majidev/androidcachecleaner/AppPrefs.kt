package com.majidev.androidcachecleaner

import android.content.Context
import android.content.SharedPreferences

class AppPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** "system", "light" or "dark". */
    var themeMode: String
        get() = prefs.getString(KEY_THEME, THEME_SYSTEM) ?: THEME_SYSTEM
        set(value) = prefs.edit().putString(KEY_THEME, value).apply()

    var thresholdMb: Int
        get() = prefs.getInt(KEY_THRESHOLD, DEFAULT_THRESHOLD_MB)
        set(value) = prefs.edit().putInt(KEY_THRESHOLD, value).apply()

    var includeSystemApps: Boolean
        get() = prefs.getBoolean(KEY_INCLUDE_SYSTEM, true)
        set(value) = prefs.edit().putBoolean(KEY_INCLUDE_SYSTEM, value).apply()

    /** Packages the user unchecked; they stay unchecked on later scans. */
    var excludedPackages: Set<String>
        get() = prefs.getStringSet(KEY_EXCLUDED, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_EXCLUDED, value.toSet()).apply()

    var introShown: Boolean
        get() = prefs.getBoolean(KEY_INTRO_SHOWN, false)
        set(value) = prefs.edit().putBoolean(KEY_INTRO_SHOWN, value).apply()

    /** User-provided labels (comma-separated), tried before the built-in ones. */
    var customStorageLabels: String
        get() = prefs.getString(KEY_STEP_STORAGE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_STEP_STORAGE, value.trim()).apply()

    var customClearLabels: String
        get() = prefs.getString(KEY_STEP_CLEAR, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_STEP_CLEAR, value.trim()).apply()

    var customConfirmLabels: String
        get() = prefs.getString(KEY_STEP_CONFIRM, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_STEP_CONFIRM, value.trim()).apply()

    /** Days between automatic runs; 0 = schedule off. */
    var scheduleDays: Int
        get() = prefs.getInt(KEY_SCHEDULE_DAYS, 0)
        set(value) = prefs.edit().putInt(KEY_SCHEDULE_DAYS, value).apply()

    /** Minutes after midnight for the scheduled run. */
    var scheduleMinuteOfDay: Int
        get() = prefs.getInt(KEY_SCHEDULE_TIME, DEFAULT_SCHEDULE_MINUTE)
        set(value) = prefs.edit().putInt(KEY_SCHEDULE_TIME, value).apply()

    var scheduleOnlyWhileCharging: Boolean
        get() = prefs.getBoolean(KEY_SCHEDULE_CHARGING, false)
        set(value) = prefs.edit().putBoolean(KEY_SCHEDULE_CHARGING, value).apply()

    /** Set when the scheduled time passed; cleared once the run starts or is skipped. */
    var autoRunDue: Boolean
        get() = prefs.getBoolean(KEY_AUTO_DUE, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_DUE, value).apply()

    var lastAutoRunAt: Long
        get() = prefs.getLong(KEY_LAST_AUTO_RUN, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_AUTO_RUN, value).apply()

    var nextAutoRunAt: Long
        get() = prefs.getLong(KEY_NEXT_AUTO_RUN, 0L)
        set(value) = prefs.edit().putLong(KEY_NEXT_AUTO_RUN, value).apply()

    val totalFreedBytes: Long
        get() = prefs.getLong(KEY_TOTAL_FREED, 0L)

    fun addFreedBytes(bytes: Long) {
        if (bytes > 0) prefs.edit().putLong(KEY_TOTAL_FREED, totalFreedBytes + bytes).apply()
    }

    companion object {
        private const val NAME = "android_cache_cleaner"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_THRESHOLD = "threshold_mb"
        private const val KEY_INCLUDE_SYSTEM = "include_system"
        private const val KEY_EXCLUDED = "excluded_packages"
        private const val KEY_INTRO_SHOWN = "intro_shown"
        private const val KEY_TOTAL_FREED = "total_freed_bytes"
        private const val KEY_SCHEDULE_DAYS = "schedule_days"
        private const val KEY_SCHEDULE_TIME = "schedule_minute_of_day"
        private const val KEY_SCHEDULE_CHARGING = "schedule_only_charging"
        private const val KEY_AUTO_DUE = "auto_run_due"
        private const val KEY_LAST_AUTO_RUN = "last_auto_run_at"
        private const val KEY_NEXT_AUTO_RUN = "next_auto_run_at"
        private const val KEY_STEP_STORAGE = "step_storage_labels"
        private const val KEY_STEP_CLEAR = "step_clear_labels"
        private const val KEY_STEP_CONFIRM = "step_confirm_labels"

        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"
        const val DEFAULT_THRESHOLD_MB = 20
        const val DEFAULT_SCHEDULE_MINUTE = 21 * 60

        /** Values offered by the threshold slider. */
        val THRESHOLD_STEPS_MB = intArrayOf(0, 1, 5, 10, 20, 50, 100, 200, 500)
    }
}
