package com.focusstudy.poc.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate

/**
 * Desktop counterpart of the Android tasbeeh widget: a persistent counter for today
 * and an all-time total. The tray menu offers the same home-screen "+1" the Android
 * widget does, and the adhkar screen shows the same counter.
 */
object TasbeehDesktop {

    private const val KEY_TODAY_PREFIX = "pref_tasbeeh_"
    private const val KEY_TOTAL = "pref_tasbeeh_total"

    var todayCount by mutableIntStateOf(0)
        private set
    var totalCount by mutableIntStateOf(0)
        private set

    private var repo: DesktopRepository? = null

    fun init(repo: DesktopRepository) {
        this.repo = repo
        todayCount = repo.syncMeta(KEY_TODAY_PREFIX + LocalDate.now())?.toIntOrNull() ?: 0
        totalCount = repo.syncMeta(KEY_TOTAL)?.toIntOrNull() ?: 0
    }

    fun increment() {
        val repo = repo ?: return
        // A day rollover without an app restart starts a fresh daily count.
        todayCount = (repo.syncMeta(KEY_TODAY_PREFIX + LocalDate.now())?.toIntOrNull() ?: 0) + 1
        totalCount += 1
        repo.putSyncMeta(KEY_TODAY_PREFIX + LocalDate.now(), todayCount.toString())
        repo.putSyncMeta(KEY_TOTAL, totalCount.toString())
    }
}
