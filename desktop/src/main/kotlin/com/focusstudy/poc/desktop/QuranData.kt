package com.focusstudy.poc.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.time.LocalDate

/**
 * بيانات المصحف والأذكار على ويندوز — نفس الملفات المضمّنة في أندرويد
 * (`app/src/main/assets/quran/`)، منسوخة حرفيًا إلى موارد سطح المكتب
 * (`desktop/src/main/resources/quran/`): نص عثماني + خريطة الصفحات +
 * أذكار حصن المسلم (بمصدرها). لا اتصال بالشبكة، لا نصوص مخترعة.
 */
data class QuranAyah(val surah: Int, val ayah: Int, val text: String)

/** نطاق سورة في صفحة: [سورة، من آية، إلى آية]. */
data class PageSurahRange(val surah: Int, val fromAyah: Int, val toAyah: Int)

data class AdhkarItem(val id: Int, val text: String, val repeat: Int)

object QuranData {
    private val json = Json { ignoreUnknownKeys = true }

    /** مستويات التكبير الخمسة في أندرويد (QuranZoom): 75% حتى 130%. */
    val ZOOM_LEVELS = listOf(0.75f, 0.875f, 1.0f, 1.15f, 1.3f)
    const val DEFAULT_ZOOM_INDEX = 2

    val SURAH_NAMES = listOf(
        "الفاتحة", "البقرة", "آل عمران", "النساء", "المائدة", "الأنعام", "الأعراف",
        "الأنفال", "التوبة", "يونس", "هود", "يوسف", "الرعد", "إبراهيم", "الحجر",
        "النحل", "الإسراء", "الكهف", "مريم", "طه", "الأنبياء", "الحج", "المؤمنون",
        "النور", "الفرقان", "الشعراء", "النمل", "القصص", "العنكبوت", "الروم",
        "لقمان", "السجدة", "الأحزاب", "سبأ", "فاطر", "يس", "الصافات", "ص",
        "الزمر", "غافر", "فصلت", "الشورى", "الزخرف", "الدخان", "الجاثية",
        "الأحقاف", "محمد", "الفتح", "الحجرات", "ق", "الذاريات", "الطور",
        "النجم", "القمر", "الرحمن", "الواقعة", "الحديد", "المجادلة", "الحشر",
        "الممتحنة", "الصف", "الجمعة", "المنافقون", "التغابن", "الطلاق",
        "التحريم", "الملك", "القلم", "الحاقة", "المعارج", "نوح", "الجن",
        "المزمل", "المدثر", "القيامة", "الإنسان", "المرسلات", "النبأ",
        "النازعات", "عبس", "التكوير", "الانفطار", "المطففين", "الانشقاق",
        "البروج", "الطارق", "الأعلى", "الغاشية", "الفجر", "البلد", "الشمس",
        "الليل", "الضحى", "الشرح", "التين", "العلق", "القدر", "البينة",
        "الزلزلة", "العاديات", "القارعة", "التكاثر", "العصر", "الهمزة",
        "الفيل", "قريش", "الماعون", "الكوثر", "الكافرون", "النصر", "المسد",
        "الإخلاص", "الفلق", "الناس",
    )

    fun surahName(number: Int): String = SURAH_NAMES.getOrNull(number - 1) ?: "سورة $number"

    private fun resourceText(path: String): String? =
        QuranData::class.java.classLoader.getResourceAsStream(path)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }

    private val ayahs: List<QuranAyah> by lazy {
        val text = resourceText("quran/quran-uthmani.txt") ?: return@lazy emptyList<QuranAyah>()
        text.lines().mapNotNull { line ->
            val parts = line.split("|", limit = 3)
            if (parts.size < 3) null
            else QuranAyah(
                parts[0].toIntOrNull() ?: return@mapNotNull null,
                parts[1].toIntOrNull() ?: return@mapNotNull null,
                parts[2],
            )
        }
    }

    /** خريطة الصفحات 1..604: رقم الصفحة → نطاقات السور فيها. */
    val pageRanges: Map<Int, List<PageSurahRange>> by lazy {
        val text = resourceText("quran/pages.json") ?: return@lazy emptyMap<Int, List<PageSurahRange>>()
        runCatching {
            val root = json.parseToJsonElement(text).jsonObject
            val pages = root["pages"]?.jsonObject ?: return@runCatching emptyMap<Int, List<PageSurahRange>>()
            pages.entries.mapNotNull { (page, value) ->
                val ranges = (value as? JsonArray)?.mapNotNull { item ->
                    val arr = item as? JsonArray ?: return@mapNotNull null
                    if (arr.size < 3) return@mapNotNull null
                    PageSurahRange(
                        arr[0].jsonPrimitive.int,
                        arr[1].jsonPrimitive.int,
                        arr[2].jsonPrimitive.int,
                    )
                } ?: return@mapNotNull null
                page.toIntOrNull()?.let { it to ranges }
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    fun pageAyahs(page: Int): List<QuranAyah> {
        val ranges = pageRanges[page] ?: return emptyList()
        return ayahs.filter { ayah ->
            ranges.any { r ->
                ayah.surah == r.surah && ayah.ayah in r.fromAyah..r.toAyah
            }
        }
    }

    fun pageTitle(page: Int): String {
        val ranges = pageRanges[page] ?: return "صفحة $page"
        val first = ranges.first()
        val last = ranges.last()
        val firstName = surahName(first.surah)
        return if (first.surah == last.surah) "سورة $firstName"
        else "سورة $firstName — سورة ${surahName(last.surah)}"
    }

    /** آية اليوم — اختيار حتمي من يوم السنة (نفس قاعدة أندرويد: مشتق، لا مخترع). */
    fun ayahOfDay(date: LocalDate = LocalDate.now()): QuranAyah? {
        if (ayahs.isEmpty()) return null
        val index = ((date.dayOfYear * 7919 + date.year * 104729) % ayahs.size).let {
            if (it < 0) it + ayahs.size else it
        }
        return ayahs[index]
    }

    val adhkar: List<AdhkarItem> by lazy {
        val text = resourceText("quran/adhkar.json") ?: return@lazy emptyList<AdhkarItem>()
        runCatching {
            val root = json.parseToJsonElement(text).jsonObject
            root["items"]?.jsonArray?.mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                AdhkarItem(
                    id = obj["id"]?.jsonPrimitive?.int ?: return@mapNotNull null,
                    text = obj["text"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                    repeat = obj["repeat"]?.jsonPrimitive?.int ?: 1,
                )
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    val adhkarSource: String by lazy {
        val text = resourceText("quran/adhkar.json") ?: return@lazy ""
        runCatching {
            json.parseToJsonElement(text).jsonObject["source"]?.jsonPrimitive?.content ?: ""
        }.getOrDefault("")
    }
}

/**
 * تقدّم الأذكار اليومي — عدد مرات التكرار المتبقية لكل ذكر، يُصفّر كل يوم.
 * محلي فقط (D-3)، يُحفظ في ملف إعدادات في مجلد بيانات التطبيق.
 */
class AdhkarProgress(private val store: DesktopPropsStore) {
    fun remaining(item: AdhkarItem, day: String): Int {
        val raw = store.get("adhkar_${item.id}_$day") ?: return item.repeat
        return raw.toIntOrNull()?.coerceIn(0, item.repeat) ?: item.repeat
    }

    fun completeOnce(item: AdhkarItem, day: String): Int {
        val next = (remaining(item, day) - 1).coerceAtLeast(0)
        store.put("adhkar_${item.id}_$day", next.toString())
        return next
    }

    fun reset(item: AdhkarItem, day: String) {
        store.put("adhkar_${item.id}_$day", item.repeat.toString())
    }

    fun doneCount(day: String): Int =
        QuranData.adhkar.count { remaining(it, day) == 0 }

    companion object {
        fun default(dataDir: File): AdhkarProgress =
            AdhkarProgress(DesktopPropsStore(File(dataDir, "adhkar.properties")))
    }
}
