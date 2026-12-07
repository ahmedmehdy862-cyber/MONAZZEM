package com.focusstudy.poc

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * حساب الورد وتتبّعه (قرار أحمد): خطة بتاريخ هدف اختيارية، وسلسلة أيام الورد، والتقدم التلقائي
 * من الصفحات التي يقرأها في المصحف. كله محلي، لا يُرسل شيء.
 */
internal object WirdPlanMath {
    const val LAST_PAGE = 604

    /** المكوث المطلوب على الصفحة لتُحسب قراءة: أكثر من ١٠ ثوانٍ (قرار أحمد). */
    const val DWELL_MS = 11_000L

    /** صفحات اليوم: بلا تاريخ هدف أو بعد مروره تبقى القيمة الثابتة؛ وإلا المتبقي ÷ الأيام المتبقية مقرّبًا لأعلى. */
    fun plannedPages(settings: WirdSettings, totalPages: Int, target: LocalDate?, today: LocalDate): Int {
        if (target == null || target.isBefore(today)) return settings.pagesPerDay
        val first = settings.startPage + totalPages
        val remaining = (LAST_PAGE - first + 1).coerceAtLeast(0)
        if (remaining == 0) return settings.pagesPerDay
        val daysLeft = (ChronoUnit.DAYS.between(today, target) + 1).toInt().coerceAtLeast(1)
        return ((remaining + daysLeft - 1) / daysLeft).coerceAtLeast(1)
    }

    /** أيام متتالية بالورد تنتهي اليوم، أو أمس إن لم يُسجَّل اليوم بعد (فلا تنكسر السلسلة قبل انتهاء اليوم). */
    fun streak(days: Set<LocalDate>, today: LocalDate): Int {
        var d = if (today in days) today else today.minusDays(1)
        var n = 0
        while (d in days) { n++; d = d.minusDays(1) }
        return n
    }

    /** نتيجة قراءة اليوم: هل اكتمل النطاق، وكم صفحة متتالية بعده قُرئت (تُحسب مقدّمًا). */
    data class Progress(val rangeDone: Boolean, val ahead: Int)

    fun progress(first: Int, last: Int, viewed: Set<Int>): Progress {
        if (first > last) return Progress(false, 0)
        val done = (first..last).all { it in viewed }
        if (!done) return Progress(false, 0)
        var p = last + 1
        var ahead = 0
        while (p <= LAST_PAGE && p in viewed) { ahead++; p++ }
        return Progress(true, ahead)
    }
}

internal object WirdPlanPrefs {
    private const val FILE = "wird_plan"
    private fun p(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun targetDate(c: Context): LocalDate? = runCatching { LocalDate.parse(p(c).getString("target", null)) }.getOrNull()
    fun setTargetDate(c: Context, d: LocalDate?) {
        p(c).edit().apply { if (d == null) remove("target") else putString("target", d.toString()) }.apply()
    }
    fun autoEnabled(c: Context): Boolean = p(c).getBoolean("auto", true)
    fun setAutoEnabled(c: Context, on: Boolean) { p(c).edit().putBoolean("auto", on).apply() }

    // الصفحات المقروءة اليوم (بعد مكوث كافٍ) وما اعتُمد منها.
    fun viewed(c: Context, day: String): MutableSet<Int> =
        if (p(c).getString("day", "") != day) mutableSetOf()
        else p(c).getString("pages", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toMutableSet()

    fun credited(c: Context, day: String): Int = if (p(c).getString("day", "") == day) p(c).getInt("credited", 0) else 0

    fun save(c: Context, day: String, pages: Set<Int>, credited: Int) {
        p(c).edit().putString("day", day).putString("pages", pages.joinToString(",")).putInt("credited", credited).apply()
    }
}

internal object WirdPlan {
    fun today(c: Context): LocalDate = LocalDate.now(AppTimeZone.zone(c))

    /** الإعدادات الفعّالة لليوم: pagesPerDay من الخطة إن وُجد تاريخ هدف. لا تُحفظ في القاعدة أبدًا. */
    fun effective(c: Context, settings: WirdSettings, totalPages: Int): WirdSettings =
        settings.copy(pagesPerDay = WirdPlanMath.plannedPages(settings, totalPages, WirdPlanPrefs.targetDate(c), today(c)))

    fun streak(c: Context): Int {
        val days = runCatching { StudyDb.get(c).wirdDays() }.getOrDefault(emptyList())
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
        return WirdPlanMath.streak(days, today(c))
    }
}

internal object WirdAuto {
    /** يُستدعى بعد مكوث المستخدم على صفحة من المصحف. يسجّل الورد تلقائيًا عند اكتمال نطاق اليوم. */
    fun onPageDwell(context: Context, page: Int) {
        val c = context.applicationContext
        if (!WirdPlanPrefs.autoEnabled(c)) return
        val db = StudyDb.get(c)
        val day = WirdPlan.today(c).toString()
        val settings = runCatching { WirdPlan.effective(c, db.wirdSettings(), db.wirdTotalPages()) }.getOrNull() ?: return
        // النطاق يُحسب قبل تسجيل اليوم (إجمالي الصفحات لا يشمل اليوم بعد)، وبعد التسجيل نعيد حسابه من أول اليوم.
        val loggedPages = runCatching { db.wirdPagesOn(day) }.getOrDefault(0)
        val total = runCatching { db.wirdTotalPages() }.getOrDefault(0) - loggedPages
        val range = wirdRange(settings.copy(pagesPerDay = WirdPlanMath.plannedPages(settings, total, WirdPlanPrefs.targetDate(c), WirdPlan.today(c))), total)
        if (range.completed) return
        val viewed = WirdPlanPrefs.viewed(c, day)
        if (page !in range.firstPage..WirdPlanMath.LAST_PAGE) return
        viewed.add(page)
        val progress = WirdPlanMath.progress(range.firstPage, range.lastPage, viewed)
        var credited = WirdPlanPrefs.credited(c, day)
        if (progress.rangeDone) {
            val pages = (range.lastPage - range.firstPage + 1) + progress.ahead
            if (credited == 0) {
                if (db.logWird(day, pages, settings.surah)) {
                    credited = pages
                    toast(c)
                    runCatching { WirdWidget.refreshAll(c) }
                } else {
                    credited = loggedPages.coerceAtLeast(pages) // سُجّل يدويًا قبل ذلك: لا نضاعفه
                }
            } else if (pages > credited) {
                db.extendWird(day, pages - credited)
                credited = pages
            }
        }
        WirdPlanPrefs.save(c, day, viewed, credited)
    }

    private fun toast(c: Context) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            Toast.makeText(c, "خلّصت ورد النهارده يا بطل ✅", Toast.LENGTH_LONG).show()
        }
    }
}

/** إعدادات الورد الذكي: قراءة المصحف تسجّل الورد تلقائيًا، وتاريخ هدف للختمة، وسلسلة الأيام. */
@Composable
internal fun WirdPlanCard(context: Context) {
    var auto by remember { mutableStateOf(WirdPlanPrefs.autoEnabled(context)) }
    var target by remember { mutableStateOf(WirdPlanPrefs.targetDate(context)) }
    val streak = remember { WirdPlan.streak(context) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("الورد يتسجّل لوحده", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Switch(checked = auto, onCheckedChange = { auto = it; WirdPlanPrefs.setAutoEnabled(context, it) })
        }
        Text(
            "لما تقعد على كل صفحة من ورد النهارده في المصحف أكتر من ١٠ ثواني، الورد بيتسجّل لوحده. التقليب السريع أو فتح الصفحة بالغلط مش بيتحسب. لو قرأت أكتر من المطلوب بيتحسب مقدّمًا.",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            target?.let { "تاريخ ختم المصحف: ${arabicDate(it)}. صفحات اليوم بتتحسب من المتبقي ÷ الأيام المتبقية." } ?: "من غير تاريخ هدف: عدد الصفحات ثابت كل يوم.",
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                val base = target ?: LocalDate.now().plusDays(60)
                android.app.DatePickerDialog(context, { _, y, m, d ->
                    val picked = LocalDate.of(y, m + 1, d)
                    target = picked
                    WirdPlanPrefs.setTargetDate(context, picked)
                }, base.year, base.monthValue - 1, base.dayOfMonth).show()
            }) { Text(if (target == null) "حدّد تاريخ الختم" else "غيّر التاريخ") }
            if (target != null) TextButton(onClick = { target = null; WirdPlanPrefs.setTargetDate(context, null) }) { Text("بدون تاريخ") }
        }
        if (streak > 0) Text("سلسلة الورد: ${indicDigits(dayCount(streak))}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}

internal val ARABIC_MONTHS = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")

/** أرقام عربية-هندية لأي نص فيه أرقام لاتينية. */
internal fun indicDigits(s: String): String = s.map { if (it in '0'..'9') ('\u0660' + (it - '0')) else it }.joinToString("")

/** «٧ مارس ٢٠٢٧» */
internal fun arabicDate(d: LocalDate): String = indicDigits("${d.dayOfMonth} ${ARABIC_MONTHS[d.monthValue - 1]} ${d.year}")
