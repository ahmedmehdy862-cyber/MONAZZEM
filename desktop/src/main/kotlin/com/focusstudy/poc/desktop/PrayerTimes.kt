package com.focusstudy.poc.desktop

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * حساب مواقيت الصلاة — خوارزمية PrayTimes القياسية (حساب فلكي دون اتصال).
 *
 * الطريقة الافتراضية هي المصرية (الفجر 19.5°، العشاء 17.5°) — نفس
 * افتراضي أندرويد (`adhan` lib، method EGYPTIAN). العصر بالمعامل
 * الشافعي (1). الدقة التقريبية المتوقعة ±1–2 دقيقة عن التقويم الرسمي؛
 * الشاشة تقول ذلك صراحةً ولا تدّعي مطابقة التقويم الرسمي دقيقةً بدقيقة.
 * لا اتصال بالشبكة ولا اعتماديات جديدة.
 */
data class PrayerTimesResult(
    val date: LocalDate,
    val fajr: LocalTime,
    val sunrise: LocalTime,
    val dhuhr: LocalTime,
    val asr: LocalTime,
    val maghrib: LocalTime,
    val isha: LocalTime,
) {
    fun all(): List<Pair<String, LocalTime>> = listOf(
        "الفجر" to fajr,
        "الشروق" to sunrise,
        "الظهر" to dhuhr,
        "العصر" to asr,
        "المغرب" to maghrib,
        "العشاء" to isha,
    )

    /** الصلاة القادمة بعد [now]، أو الفجر في اليوم التالي إن انتهى اليوم. */
    fun nextPrayer(now: LocalTime): Pair<String, LocalTime> {
        for ((name, time) in all()) {
            if (name == "الشروق") continue
            if (now.isBefore(time)) return name to time
        }
        return "الفجر" to fajr
    }
}

object PrayerTimes {
    /** القاهرة — افتراضي أندرويد نفسه (موقع المستخدم من إعدادات الصلاة). */
    const val DEFAULT_LATITUDE = 30.0444
    const val DEFAULT_LONGITUDE = 31.2357
    const val FAJR_ANGLE = 19.5
    const val ISHA_ANGLE = 17.5

    private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")

    fun format(time: LocalTime): String = time.format(TIME_FORMAT)

    /** يحسب مواقيت [date] لخط العرض/الطول المعطيين (الطريقة المصرية). */
    fun compute(
        date: LocalDate,
        latitude: Double = DEFAULT_LATITUDE,
        longitude: Double = DEFAULT_LONGITUDE,
        zone: ZoneId = ZoneId.systemDefault(),
    ): PrayerTimesResult {
        val jd = julianDate(date.year, date.monthValue, date.dayOfMonth) -
            longitude / (15.0 * 24.0)
        val d = sunDeclination(jd)
        val eq = equationOfTime(jd)
        val tzHours = zone.rules.getOffset(
            LocalDateTime.of(date, LocalTime.NOON).atZone(zone).toInstant()
        ).totalSeconds / 3600.0
        val noon = 12.0 + tzHours - longitude / 15.0 - eq

        fun timeFor(angleDeg: Double, afterNoon: Boolean): Double {
            val latRad = Math.toRadians(latitude)
            val angleRad = Math.toRadians(angleDeg)
            val cosH = (sin(angleRad) - sin(d) * sin(latRad)) / (cos(d) * cos(latRad))
            val h = Math.toDegrees(acos(cosH.coerceIn(-1.0, 1.0))) / 15.0
            return if (afterNoon) noon + h else noon - h
        }

        // العصر (شافعي): الارتفاع = arccot(1 + tan|خط العرض − الميل|).
        val asrAlt = atan(1.0 / (1.0 + tan(Math.abs(Math.toRadians(latitude) - d))))
        val asrHour = run {
            val latRad = Math.toRadians(latitude)
            val cosH = (sin(asrAlt) - sin(d) * sin(latRad)) / (cos(d) * cos(latRad))
            noon + Math.toDegrees(acos(cosH.coerceIn(-1.0, 1.0))) / 15.0
        }
        fun toTime(hours: Double): LocalTime {
            val h = ((hours % 24.0) + 24.0) % 24.0
            val minutes = ((h - h.toInt()) * 60.0).toInt()
            val seconds = (((h - h.toInt()) * 60.0 - minutes) * 60.0).toInt()
            return LocalTime.of(h.toInt(), minutes, seconds)
        }
        return PrayerTimesResult(
            date = date,
            fajr = toTime(timeFor(-FAJR_ANGLE, afterNoon = false)),
            sunrise = toTime(timeFor(-0.833, afterNoon = false)),
            dhuhr = toTime(noon),
            asr = toTime(asrHour),
            maghrib = toTime(timeFor(-0.833, afterNoon = true)),
            isha = toTime(timeFor(-ISHA_ANGLE, afterNoon = true)),
        )
    }

    private fun julianDate(year: Int, month: Int, day: Int): Double {
        val y = if (month <= 2) year - 1 else year
        val m = if (month <= 2) month + 12 else month
        val a = y / 100
        val b = 2 - a + a / 4
        return (365.25 * (y + 4716)).toInt() + (30.6001 * (m + 1)).toInt() + day + b - 1524.5
    }

    private fun sunPosition(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = (357.529 + 0.98560028 * d) % 360.0
        val q = (280.459 + 0.98564736 * d) % 360.0
        val l = (q + 1.915 * sin(Math.toRadians(g)) + 0.020 * sin(Math.toRadians(2 * g))) % 360.0
        val e = 23.439 - 0.00000036 * d
        // atan2 يعالج الأرباع الأربعة بنفسه — الصيغة بـ atan + تصحيح يدوي
        // للأرباع كانت تعطي مطلعًا مستقيمًا خاطئًا بـ 12 ساعة (خطأ أثبته
        // اختبار prayerTimesCairoOrdered: معادلة الزمن -11.8 ساعة).
        val eRad = Math.toRadians(e)
        val lRad = Math.toRadians(l)
        var raHours = Math.toDegrees(atan2(cos(eRad) * sin(lRad), cos(lRad))) / 15.0
        if (raHours < 0) raHours += 24.0
        val decl = asin(sin(eRad) * sin(lRad))
        return raHours to decl
    }

    private fun equationOfTime(jd: Double): Double {
        val (ra, _) = sunPosition(jd)
        val d = jd - 2451545.0
        val q = (280.459 + 0.98564736 * d) % 360.0
        var eqt = q / 15.0 - ra
        if (eqt > 12) eqt -= 24
        if (eqt < -12) eqt += 24
        return eqt
    }

    private fun sunDeclination(jd: Double): Double = sunPosition(jd).second
}
