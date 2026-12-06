package com.focusstudy.poc.desktop

/**
 * Arabic counts the way people say them, because "5 مهمة" reads wrong in a reminder.
 * Singular 1, dual 2, plural 3–10, and the tamyiz singular again from 11 up.
 * [gen] gives the genitive dual (after منذ، في، من، مع...): «يومين» instead of «يومان».
 */
private fun arabicCount(
    count: Int,
    zero: String,
    one: String,
    two: String,
    twoGen: String,
    few: String,
    many: String,
    gen: Boolean
): String = when {
    count <= 0 -> zero
    count == 1 -> one
    count == 2 -> if (gen) twoGen else two
    count in 3..10 -> "$count $few"
    else -> "$count $many"
}

internal fun taskCount(count: Int, gen: Boolean = false): String =
    arabicCount(count, "لا مهام", "مهمة واحدة", "مهمتان", "مهمتين", "مهام", "مهمة", gen)

/** "عندك ٣ مهام" / "متبقية مهمة واحدة" with the verb kept outside the count. */
internal fun taskCountWith(count: Int, prefix: String): String =
    if (count <= 0) prefix else "$prefix ${taskCount(count)}"

internal fun minuteCount(count: Int, gen: Boolean = false): String =
    arabicCount(count, "لا دقائق", "دقيقة واحدة", "دقيقتان", "دقيقتين", "دقائق", "دقيقة", gen)

internal fun dayCount(count: Int, gen: Boolean = false): String =
    arabicCount(count, "لا أيام", "يوم واحد", "يومان", "يومين", "أيام", "يومًا", gen)

internal fun pageCount(count: Int, gen: Boolean = false): String =
    arabicCount(count, "لا صفحات", "صفحة واحدة", "صفحتان", "صفحتين", "صفحات", "صفحة", gen)

internal fun sessionCount(count: Int, gen: Boolean = false): String =
    arabicCount(count, "لا جلسات", "جلسة واحدة", "جلستان", "جلستين", "جلسات", "جلسة", gen)

internal fun habitCount(count: Int, gen: Boolean = false): String =
    arabicCount(count, "لا عادات", "عادة واحدة", "عادتان", "عادتين", "عادات", "عادة", gen)

internal fun lessonCount(count: Int, gen: Boolean = false): String =
    arabicCount(count, "لا دروس", "درس واحد", "درسان", "درسين", "دروس", "درسًا", gen)

internal fun timesCount(count: Int, gen: Boolean = false): String =
    arabicCount(count, "لا مرات", "مرة واحدة", "مرتان", "مرتين", "مرات", "مرة", gen)

/** Feminine adjective agreeing with a counted noun: dual takes «ـتان», the rest stay singular. */
internal fun countAdj(count: Int, adjective: String): String =
    if (count == 2 && adjective.endsWith("ة")) adjective.dropLast(1) + "تان" else adjective
