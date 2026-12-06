package com.focusstudy.poc.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * بيانات المصحف والأذكار على ويندوز: نفس ملفات أندرويد حرفيًا (نص تنزيل العثماني،
 * خريطة صفحات مصحف المدينة، حصن المسلم) مضمّنة كموارد، فتعمل دون إنترنت.
 */
data class QuranAyah(val surah: Int, val ayah: Int, val text: String)

data class QuranPageRange(val surah: Int, val from: Int, val to: Int)

data class SurahInfo(val number: Int, val name: String, val ayahs: Int, val page: Int)

class QuranIndex(
    val ayahs: List<QuranAyah>,
    private val byKey: Map<Pair<Int, Int>, Int>,
    val pages: Map<Int, List<QuranPageRange>>,
    val juzStartPage: Map<Int, Int>,
    val surahs: List<SurahInfo>,
) {
    fun ayah(surah: Int, ayah: Int): QuranAyah? = byKey[surah to ayah]?.let { ayahs[it] }
    fun surahName(n: Int): String = surahs.firstOrNull { it.number == n }?.name.orEmpty()
}

data class AdhkarItem(val id: Int, val text: String, val repeat: Int, val virtue: String? = null)

data class AdhkarIndex(val source: String, val chapter: String, val items: List<AdhkarItem>)

object QuranAdhkarData {
    private fun resource(path: String): ByteArray =
        QuranAdhkarData::class.java.classLoader.getResourceAsStream(path)?.use { it.readBytes() }
            ?: error("المورد غير موجود: $path")

    val quran: QuranIndex? by lazy { runCatching { loadQuran() }.getOrNull() }
    val adhkar: AdhkarIndex? by lazy { runCatching { loadAdhkar() }.getOrNull() }

    private fun loadQuran(): QuranIndex {
        val ayahs = ArrayList<QuranAyah>(6236)
        val byKey = HashMap<Pair<Int, Int>, Int>(6236)
        resource("quran/quran-uthmani.txt").toString(Charsets.UTF_8).lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            val first = line.indexOf('|')
            val second = line.indexOf('|', first + 1)
            if (first <= 0 || second <= first) return@forEach
            val surah = line.substring(0, first).toIntOrNull() ?: return@forEach
            val ayah = line.substring(first + 1, second).toIntOrNull() ?: return@forEach
            val text = line.substring(second + 1)
            if (text.isBlank()) return@forEach
            byKey[surah to ayah] = ayahs.size
            ayahs.add(QuranAyah(surah, ayah, text))
        }
        require(ayahs.size == 6236) { "عدد آيات المصحف غير مكتمل: ${ayahs.size}" }
        val root: JsonObject = Json.parseToJsonElement(resource("quran/pages.json").toString(Charsets.UTF_8)).jsonObject
        val pages = HashMap<Int, List<QuranPageRange>>(604)
        for ((key, value) in root.getValue("pages").jsonObject) {
            val page = key.toIntOrNull() ?: continue
            pages[page] = value.jsonArray.map { r ->
                val a: JsonArray = r.jsonArray
                QuranPageRange(a[0].jsonPrimitive.int, a[1].jsonPrimitive.int, a[2].jsonPrimitive.int)
            }
        }
        require(pages.size == 604) { "خريطة الصفحات غير مكتملة: ${pages.size}" }
        val juz = HashMap<Int, Int>(30)
        for ((key, value) in root.getValue("juz").jsonObject) {
            juz[key.toIntOrNull() ?: continue] = value.jsonPrimitive.int
        }
        val surahs = root.getValue("surahs").jsonArray.map {
            val o = it.jsonObject
            SurahInfo(o.getValue("n").jsonPrimitive.int, o.getValue("name").jsonPrimitive.content, o.getValue("ayahs").jsonPrimitive.int, o.getValue("page").jsonPrimitive.int)
        }
        require(surahs.size == 114) { "أسماء السور غير مكتملة: ${surahs.size}" }
        return QuranIndex(ayahs, byKey, pages, juz, surahs)
    }

    private fun loadAdhkar(): AdhkarIndex {
        val root = Json.parseToJsonElement(resource("quran/adhkar.json").toString(Charsets.UTF_8)).jsonObject
        val items = root.getValue("items").jsonArray.map {
            val o = it.jsonObject
            AdhkarItem(o.getValue("id").jsonPrimitive.int, o.getValue("text").jsonPrimitive.content, o.getValue("repeat").jsonPrimitive.int.coerceAtLeast(1),
                o["virtue"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() })
        }
        require(items.isNotEmpty()) { "قائمة الأذكار فارغة" }
        return AdhkarIndex(root["source"]?.jsonPrimitive?.content.orEmpty(), root["chapter"]?.jsonPrimitive?.content.orEmpty(), items)
    }
}
