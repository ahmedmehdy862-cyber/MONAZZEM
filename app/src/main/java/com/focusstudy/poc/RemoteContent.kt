package com.focusstudy.poc

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * محتوى يصل بلا APK جديد: ملف JSON واحد صغير على الريبو العام، بلا أي معرّف للمستخدم في الطلب.
 * يُقبل المحتوى بعد تحقق صارم (حجم، مضيفون مسموحون، معرّفات، طول النصوص، كلمات ممنوعة)، وأي عنصر
 * غير صالح يُسقَط وحده ولا يُسقط الباقي. ما لم يصل أو لم يصلح، يبقى المدمج في التطبيق كما هو.
 *
 * الأقسام: switches (مفاتيح إيقاف)، quran (قراء وإذاعات مضافة أو مصحَّحة وقائمة إيقاف)،
 * whatsNew (ما الجديد)، phrases (عبارات إضافية للمساعد)، workouts (خطط تمارين).
 * لا يُغيَّر هنا أي كود أو صلاحية أو قاعدة بيانات: هذا للبيانات فقط.
 */
internal data class WhatsNewItem(val id: String, val date: String, val title: String, val body: String)

internal data class RemoteContentData(
    val version: Int = 0,
    val switchesOff: Set<String> = emptySet(),
    val reciters: List<QuranReciter> = emptyList(),
    val stations: List<QuranStation> = emptyList(),
    val killed: Set<String> = emptySet(),
    val whatsNew: List<WhatsNewItem> = emptyList(),
    val phrases: Map<VoiceScene, List<String>> = emptyMap(),
    val workouts: Map<String, WorkoutPlan> = emptyMap()
)

internal object RemoteSwitches {
    /** مفاتيح معروفة فقط؛ أي مفتاح آخر يُتجاهل. */
    val KNOWN = setOf("quranAudio", "themeStore", "tour", "whatsNew")
    @Volatile var off: Set<String> = emptySet()
    fun enabled(key: String): Boolean = key !in off
}

internal object RemoteContent {
    const val MAX_BYTES = 200_000
    const val FILE_NAME_PREFS = "remote_content"
    private const val KEY_JSON = "json"
    private const val KEY_LAST = "last_fetch"
    private const val REFRESH_MS = 24L * 60 * 60 * 1000

    val URLS = listOf(
        "https://raw.githubusercontent.com/ahmedmehdy862-cyber/MONAZZEM/main/remote/content.json",
        "https://cdn.jsdelivr.net/gh/ahmedmehdy862-cyber/MONAZZEM@main/remote/content.json"
    )

    private val ID = Regex("[a-z0-9_]{2,40}")
    private val PLACEHOLDERS = setOf("name", "count", "task", "subject", "days", "mark")
    private val DAYS = setOf("السبت", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة")

    @Volatile var current: RemoteContentData = RemoteContentData()
        private set

    private fun text(o: JSONObject, key: String, max: Int): String? =
        o.optString(key, "").trim().takeIf { it.isNotEmpty() && it.length <= max && '<' !in it && '>' !in it }

    /** تحليل صرف: لا يرمي أبدًا، ويُرجع null إذا لم يكن الملف صالحًا أصلًا. */
    fun parse(json: String): RemoteContentData? = runCatching {
        if (json.length > MAX_BYTES) return null
        val root = JSONObject(json)
        if (root.optInt("schema", 0) != 1) return null
        RemoteContentData(
            version = root.optInt("version", 0),
            switchesOff = parseSwitches(root.optJSONObject("switches")),
            reciters = parseReciters(root.optJSONObject("quran")?.optJSONArray("reciters")),
            stations = parseStations(root.optJSONObject("quran")?.optJSONArray("stations")),
            killed = parseIds(root.optJSONObject("quran")?.optJSONArray("killed")),
            whatsNew = parseWhatsNew(root.optJSONArray("whatsNew")),
            phrases = parsePhrases(root.optJSONObject("phrases")),
            workouts = parseWorkouts(root.optJSONObject("workouts")?.optJSONArray("plans"))
        )
    }.getOrNull()

    private fun parseSwitches(o: JSONObject?): Set<String> {
        o ?: return emptySet()
        return RemoteSwitches.KNOWN.filter { o.has(it) && !o.optBoolean(it, true) }.toSet()
    }

    private fun objects(arr: JSONArray?, cap: Int): List<JSONObject> =
        if (arr == null) emptyList() else (0 until minOf(arr.length(), cap)).mapNotNull { arr.optJSONObject(it) }

    private fun parseIds(arr: JSONArray?): Set<String> =
        if (arr == null) emptySet()
        else (0 until minOf(arr.length(), 100)).mapNotNull { arr.optString(it).takeIf { s -> s.matches(ID) } }.toSet()

    private fun parseReciters(arr: JSONArray?): List<QuranReciter> = objects(arr, 60).mapNotNull { o ->
        val id = o.optString("id").takeIf { it.matches(ID) } ?: return@mapNotNull null
        val base = o.optString("base").trim()
        if (!QuranAudioCatalog.isAllowedUrl(base) || !base.endsWith("/")) return@mapNotNull null
        QuranReciter(id, text(o, "nameAr", 60) ?: return@mapNotNull null, text(o, "riwaya", 60) ?: "حفص عن عاصم - مرتل", base)
    }

    private fun parseStations(arr: JSONArray?): List<QuranStation> = objects(arr, 60).mapNotNull { o ->
        val id = o.optString("id").takeIf { it.matches(ID) } ?: return@mapNotNull null
        val url = o.optString("url").trim()
        if (!QuranAudioCatalog.isAllowedUrl(url)) return@mapNotNull null
        QuranStation(id, text(o, "nameAr", 60) ?: return@mapNotNull null, url, text(o, "note", 80) ?: "تلاوة متواصلة")
    }

    private fun parseWhatsNew(arr: JSONArray?): List<WhatsNewItem> = objects(arr, 20).mapNotNull { o ->
        val id = o.optString("id").takeIf { it.matches(ID) } ?: return@mapNotNull null
        val date = o.optString("date").takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) } ?: return@mapNotNull null
        val title = text(o, "title", 80) ?: return@mapNotNull null
        val body = text(o, "body", 400) ?: return@mapNotNull null
        if (Voice.isForbidden(title) || Voice.isForbidden(body)) return@mapNotNull null
        WhatsNewItem(id, date, title, body)
    }

    /** عبارات إضافية لكل مشهد؛ مشهد «يوم صعب» لا يقبل إضافات أبدًا. */
    private fun parsePhrases(o: JSONObject?): Map<VoiceScene, List<String>> {
        o ?: return emptyMap()
        val out = LinkedHashMap<VoiceScene, List<String>>()
        for (scene in VoiceScene.entries) {
            if (scene == VoiceScene.HARD_DAY) continue
            val arr = o.optJSONArray(scene.key) ?: continue
            val lines = (0 until minOf(arr.length(), 40)).mapNotNull { arr.optString(it).trim().takeIf { s -> phraseOk(s) } }
            if (lines.isNotEmpty()) out[scene] = lines.distinct()
        }
        return out
    }

    internal fun phraseOk(s: String): Boolean {
        if (s.isEmpty() || s.length > 160 || '<' in s || '>' in s) return false
        if (Voice.isForbidden(s)) return false
        val used = Regex("\\{([a-z]+)\\}").findAll(s).map { it.groupValues[1] }.toSet()
        return PLACEHOLDERS.containsAll(used)
    }

    /** مفتاح الخطة: place:gender. كل تمرين يجب أن يملك دليلًا مدمجًا برسمه، وإلا تُسقط الخطة كلها. */
    private fun parseWorkouts(arr: JSONArray?): Map<String, WorkoutPlan> {
        val out = LinkedHashMap<String, WorkoutPlan>()
        for (o in objects(arr, 4)) {
            val place = WorkoutPlace.entries.firstOrNull { it.key == o.optString("place") } ?: continue
            val gender = FitnessGender.entries.firstOrNull { it.name.equals(o.optString("gender"), true) } ?: continue
            val days = objects(o.optJSONArray("days"), 7).map { d ->
                val label = d.optString("dayLabel").takeIf { it in DAYS } ?: return@map null
                val focus = text(d, "focus", 60) ?: return@map null
                val exs = objects(d.optJSONArray("exercises"), 12).map { e ->
                    val id = e.optString("id")
                    if (exerciseGuide(id) == null) return@map null
                    val name = text(e, "name", 60) ?: return@map null
                    val sets = e.optInt("sets", 0).takeIf { it in 1..10 } ?: return@map null
                    val reps = text(e, "reps", 24) ?: return@map null
                    val rest = e.optInt("restSec", -1).takeIf { it in 0..300 } ?: return@map null
                    Exercise(id, name, sets, reps, rest)
                }
                if (exs.isEmpty() || exs.any { it == null }) null else WorkoutDay(label, focus, exs.filterNotNull())
            }
            if (days.size !in 3..7 || days.any { it == null }) continue
            out["${place.key}:${gender.name}"] = WorkoutPlan(place, gender, days.filterNotNull())
        }
        return out
    }

    /** يطبّق المحتوى على الكتالوجات والمفاتيح الحية. */
    fun apply(data: RemoteContentData) {
        current = data
        RemoteSwitches.off = data.switchesOff
        QuranAudioCatalog.remoteReciters = data.reciters
        QuranAudioCatalog.remoteStations = data.stations
        QuranAudioCatalog.remoteKilled = data.killed
    }

    fun workoutOverride(place: WorkoutPlace, gender: FitnessGender): WorkoutPlan? =
        current.workouts["${place.key}:${gender.name}"]

    fun phrases(scene: VoiceScene): List<String> = current.phrases[scene].orEmpty()

    /** عند بدء التطبيق، حتى بلا إنترنت: آخر محتوى صالح محفوظ. */
    fun applyCached(context: Context) {
        val stored = context.getSharedPreferences(FILE_NAME_PREFS, Context.MODE_PRIVATE).getString(KEY_JSON, null) ?: return
        parse(stored)?.let { apply(it) }
    }

    /** يجلب ويحفظ إن كان الملف صالحًا؛ مرة كل 24 ساعة. محجوب، مكانه Dispatchers.IO. */
    fun refreshIfDue(context: Context, force: Boolean = false): Boolean {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(FILE_NAME_PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong(KEY_LAST, 0L) < REFRESH_MS) return false
        if (!OfflineFirst.isOnline(app)) return false
        for (url in URLS) {
            val body = runCatching {
                val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                try {
                    if (conn.responseCode !in 200..299) null
                    else conn.inputStream.use { it.readBytes().takeIf { b -> b.size <= MAX_BYTES } }?.toString(Charsets.UTF_8)
                } finally { conn.disconnect() }
            }.getOrNull() ?: continue
            val parsed = parse(body) ?: continue
            prefs.edit().putString(KEY_JSON, body).putLong(KEY_LAST, now).apply()
            apply(parsed)
            return true
        }
        return false
    }
}
