package com.focusstudy.poc

import android.content.Context

/**
 * Opt-in switch for putting the prayer log into the encrypted sync. Off by default: until the
 * person turns it on, no prayer record is built, sent, pulled or applied. The switch lives in its
 * own preferences file so clearing the sync stamps never turns it on or off.
 */
internal object PrayerLogSync {
    private const val FILE = "prayer_log_sync"
    private const val KEY = "enabled"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY, enabled).commit()
        if (enabled) runCatching { AutoSync.notifyLocalChange(context) }
    }
}
