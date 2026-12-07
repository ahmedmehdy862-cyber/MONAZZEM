package com.focusstudy.poc.desktop

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * حساب الورد على ويندوز (نفس منطق أندرويد): تاريخ هدف اختياري، سلسلة الأيام،
 * والتقدم التلقائي من صفحات المصحف التي يمكث عليها. كله محلي.
 */
internal object WirdPlanMathDesktop {
    const val LAST_PAGE = 604

    /** المكوث المطلوب على الصفحة لتُحسب قراءة: أكثر من ١٠ ثوانٍ (قرار أحمد). */
    const val DWELL_MS = 11_000L

    fun plannedPages(settings: WirdSettings, totalPages: Int, target: LocalDate?, today: LocalDate): Int {
        if (target == null || target.isBefore(today)) return settings.pagesPerDay
        val first = settings.startPage + totalPages
        val remaining = (LAST_PAGE - first + 1).coerceAtLeast(0)
        if (remaining == 0) return settings.pagesPerDay
        val daysLeft = (ChronoUnit.DAYS.between(today, target) + 1).toInt().coerceAtLeast(1)
        return ((remaining + daysLeft - 1) / daysLeft).coerceAtLeast(1)
    }

    fun streak(days: Set<LocalDate>, today: LocalDate): Int {
        var d = if (today in days) today else today.minusDays(1)
        var n = 0
        while (d in days) { n++; d = d.minusDays(1) }
        return n
    }

    data class Progress(val rangeDone: Boolean, val ahead: Int)

    fun progress(first: Int, last: Int, viewed: Set<Int>): Progress {
        if (first > last) return Progress(false, 0)
        if (!(first..last).all { it in viewed }) return Progress(false, 0)
        var p = last + 1
        var ahead = 0
        while (p <= LAST_PAGE && p in viewed) { ahead++; p++ }
        return Progress(true, ahead)
    }
}

internal object WirdPlanDesktop {
    private const val TARGET = "pref_wird_target"
    private const val AUTO = "pref_wird_auto"
    private const val VIEWED = "pref_wird_viewed" // "day|1,2,3"
    private const val CREDITED = "pref_wird_credited" // "day|n"

    fun targetDate(repo: DesktopRepository): LocalDate? =
        runCatching { LocalDate.parse(repo.syncMeta(TARGET)) }.getOrNull()

    fun setTargetDate(repo: DesktopRepository, d: LocalDate?) = repo.putSyncMeta(TARGET, d?.toString().orEmpty())
    fun autoEnabled(repo: DesktopRepository) = repo.syncMeta(AUTO) != "0"
    fun setAuto(repo: DesktopRepository, on: Boolean) = repo.putSyncMeta(AUTO, if (on) "1" else "0")

    /** الإعدادات الفعّالة لليوم؛ لا تُحفظ في القاعدة. */
    fun effective(repo: DesktopRepository, settings: WirdSettings, total: Int, today: LocalDate = LocalDate.now()): WirdSettings =
        settings.copy(pagesPerDay = WirdPlanMathDesktop.plannedPages(settings, total, targetDate(repo), today))

    fun streak(repo: DesktopRepository, today: LocalDate = LocalDate.now()): Int =
        WirdPlanMathDesktop.streak(
            repo.allWirdLogs().mapNotNull { runCatching { LocalDate.parse(it.day) }.getOrNull() }.toSet(), today,
        )

    private fun readDay(repo: DesktopRepository, key: String, day: String): String? =
        repo.syncMeta(key)?.takeIf { it.startsWith("$day|") }?.substringAfter('|')

    /** يُستدعى بعد مكوث على صفحة. يرجع true إن سجّل الورد الآن. */
    fun onPageDwell(repo: DesktopRepository, page: Int, today: LocalDate = LocalDate.now()): Boolean {
        if (!autoEnabled(repo)) return false
        val day = today.toString()
        val base = repo.wirdSettings()
        val allTotal = repo.wirdTotalPages()
        val loggedToday = repo.allWirdLogs().firstOrNull { it.day == day }?.pages ?: 0
        val total = allTotal - loggedToday
        val settings = effective(repo, base, total, today)
        if (settings.isCompleted(total)) return false
        val first = settings.nextPage(total)
        val last = minOf(first + settings.pagesPerDay - 1, 604)
        if (page < first) return false
        val viewed = readDay(repo, VIEWED, day).orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toMutableSet()
        viewed.add(page)
        val progress = WirdPlanMathDesktop.progress(first, last, viewed)
        var credited = readDay(repo, CREDITED, day)?.toIntOrNull() ?: 0
        var logged = false
        if (progress.rangeDone) {
            val pages = (last - first + 1) + progress.ahead
            if (credited == 0) {
                if (repo.logWird(day, pages, base.surah)) { credited = pages; logged = true }
                else credited = loggedToday.coerceAtLeast(pages)
            } else if (pages > credited) {
                repo.upsertWirdFromSync(day, loggedToday + (pages - credited), base.surah)
                credited = pages
            }
        }
        repo.putSyncMeta(VIEWED, "$day|${viewed.joinToString(",")}")
        repo.putSyncMeta(CREDITED, "$day|$credited")
        return logged
    }
}

internal val ARABIC_MONTHS_D = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")

/** أرقام عربية-هندية لأي نص فيه أرقام لاتينية. */
internal fun indicDigitsD(s: String): String = s.map { if (it in '0'..'9') ('\u0660' + (it - '0')) else it }.joinToString("")

/** «٧ مارس ٢٠٢٧» */
internal fun arabicDateD(d: LocalDate): String = indicDigitsD("${d.dayOfMonth} ${ARABIC_MONTHS_D[d.monthValue - 1]} ${d.year}")
