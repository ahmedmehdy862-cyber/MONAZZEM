package com.focusstudy.poc

import android.content.Context
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.random.Random

/**
 * The Monazzem companion's voice: short Egyptian-Arabic clips played on companion
 * moments (greeting, encouragement, achievement, gentle reminders).
 *
 * Clips are never bundled in the APK. They download once from the assets host and are
 * verified byte-for-byte against the signed-by-us catalog (size + SHA-256) before a
 * single sound plays, exactly like the adhkar recitation audio. The catalog carries a
 * version: when the temporary AI voices are replaced by Ahmed's human recordings, the
 * version bump alone invalidates cached files and every device picks up the human
 * voice on its next download pass — no app update needed.
 *
 * House rules (Ahmed's): a mute switch in settings; the companion never talks during
 * a focus session; moments are capped so the voice stays a treat, not noise.
 * Any failure (offline, unverified file, missing clip) skips the moment silently.
 */
internal object CharacterVoice {

    enum class Category { GREETING, ENCOURAGE, ACHIEVE, REMIND, ADHKAR, FOCUS_INVITE }

    private const val PREFS = "character_voice"
    private const val KEY_STYLE = "style"
    private const val KEY_DAY_PREFIX = "day_"
    private const val KEY_TIME_PREFIX = "time_"

    /** Greeting/reminder/adhkar moments play at most once per day; cheers and
     *  encouragement at most once per ten minutes; a focus invitation once per 2h. */
    private const val MIN_GAP_CHEER_MS = 10 * 60_000L
    private const val MIN_GAP_FOCUS_INVITE_MS = 2 * 60 * 60_000L

    private val BASE_URLS = listOf(
        "https://cdn.jsdelivr.net/gh/ahmedmehdy862-cyber/monazzem-assets@main/character-voice/v1/",
        "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/character-voice/v1/"
    )

    private val GREETING_MORNING = listOf("gm1", "gm2")
    private val GREETING_EVENING = listOf("ge1")
    private val ENCOURAGE = listOf("en1", "en2", "en3", "en4")
    private val ACHIEVE = listOf("td1", "td2", "td3", "td4")
    private val REMIND = listOf("rm1", "rm2")
    private val ADHKAR = listOf("ad1")
    private val FOCUS_INVITE = listOf("fo1", "fo2")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var catalog: Catalog? = null
    @Volatile private var playing = false

    data class Entry(val sizeBytes: Long, val sha256: String)
    data class Catalog(val version: Int, val voices: Map<String, Map<String, Entry>>)

    /** الاختيار: لا صوت (الافتراضي حتى يختار المستخدم)، أو ولد، أو بنت. */
    fun style(context: Context): CompanionVoiceStyle? =
        CompanionVoiceStyle.fromKey(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STYLE, null))

    fun setStyle(context: Context, style: CompanionVoiceStyle?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (style == null) remove(KEY_STYLE) else putString(KEY_STYLE, style.key)
        }.apply()
    }

    fun isMuted(context: Context): Boolean = style(context) == null

    private fun companionEnabled(context: Context): Boolean =
        context.getSharedPreferences(FocusPreferences.FILE, Context.MODE_PRIVATE)
            .getBoolean("companion_3d_enabled", true)

    private fun voiceKey(context: Context): String =
        if (PixelAvatarStore.current(context) == PixelAvatarKind.BOY) "boy" else "girl"

    /** The gate every moment passes through: mute, companion visibility, never during
     *  focus, never over adhkar recitation, and the per-category caps. */
    private fun allowedNow(context: Context, category: Category): Boolean {
        if (isMuted(context) || !companionEnabled(context)) return false
        if (SessionEngine.active.value != null) return false
        if (AdhkarRecitePlayer.state?.playing == true) return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return when (category) {
            Category.GREETING, Category.REMIND, Category.ADHKAR -> {
                val today = java.time.LocalDate.now(AppTimeZone.zone(context)).toString()
                prefs.getString(KEY_DAY_PREFIX + category.name, null) != today
            }
            Category.ACHIEVE, Category.ENCOURAGE ->
                System.currentTimeMillis() - prefs.getLong(KEY_TIME_PREFIX + category.name, 0L) >= MIN_GAP_CHEER_MS
            Category.FOCUS_INVITE ->
                System.currentTimeMillis() - prefs.getLong(KEY_TIME_PREFIX + category.name, 0L) >= MIN_GAP_FOCUS_INVITE_MS
        }
    }

    private fun markPlayed(context: Context, category: Category) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        when (category) {
            Category.GREETING, Category.REMIND, Category.ADHKAR ->
                prefs.putString(KEY_DAY_PREFIX + category.name, java.time.LocalDate.now(AppTimeZone.zone(context)).toString())
            else -> prefs.putLong(KEY_TIME_PREFIX + category.name, System.currentTimeMillis())
        }
        prefs.apply()
    }

    @Volatile private var lastCaptionMs = 0L

    /**
     * جملة تشجيع التسبيح بصوت الشخصية (قرار أحمد ٧ ديسمبر: صوت + نص، الولد افتراضيًا).
     * تحترم زر الصوت (مكتوم = صامت)، وإخفاء الشخصية، وجلسة التركيز، والتلاوة، والمكالمة؛
     * وبينها ٢٠ ثانية على الأقل حتى لا تتحول لضجيج.
     */
    fun speakCaption(context: Context, text: String) {
        val app = context.applicationContext
        if (isMuted(app) || !companionEnabled(app)) return
        if (SessionEngine.active.value != null) return
        if (AdhkarRecitePlayer.state?.playing == true) return
        val now = System.currentTimeMillis()
        if (now - lastCaptionMs < 20_000L) return
        val style = style(app) ?: return
        lastCaptionMs = now
        scope.launch { CompanionSpeech.speak(app, text, style) }
    }

    /** Fire-and-forget: plays one clip for the moment if the gate allows. */
    fun play(context: Context, category: Category) {
        val appContext = context.applicationContext
        if (!allowedNow(appContext, category)) return
        scope.launch { playInternal(appContext, category) }
    }

    private fun idsFor(context: Context, category: Category): List<String> = when (category) {
        Category.GREETING -> {
            val hour = java.time.LocalTime.now(AppTimeZone.zone(context)).hour
            if (hour in 5..15) GREETING_MORNING else GREETING_EVENING
        }
        Category.ENCOURAGE -> ENCOURAGE
        Category.ACHIEVE -> ACHIEVE
        Category.REMIND -> REMIND
        Category.ADHKAR -> ADHKAR
        Category.FOCUS_INVITE -> FOCUS_INVITE
    }

    private fun dir(context: Context): File = File(context.filesDir, "character-voice")

    private fun localFile(context: Context, voice: String, name: String): File =
        File(File(dir(context), voice), name)

    private fun fetchBytes(url: String): ByteArray? {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        try {
            if (conn.responseCode !in 200..299) return null
            return conn.inputStream.use { it.readBytes() }
        } catch (e: Exception) {
            return null
        } finally {
            conn.disconnect()
        }
    }

    /** Network first, disk-cached copy as the offline fallback. Blocking; IO only. */
    private fun catalog(context: Context): Catalog? {
        catalog?.let { return it }
        val cacheFile = File(dir(context), "catalog.json")
        val bytes = BASE_URLS.asSequence().mapNotNull { fetchBytes(it + "catalog.json") }.firstOrNull()
        if (bytes != null) runCatching {
            cacheFile.parentFile?.mkdirs()
            cacheFile.writeBytes(bytes)
        }
        val jsonBytes = bytes ?: runCatching { cacheFile.readBytes() }.getOrNull() ?: return null
        val parsed = runCatching {
            val json = JSONObject(jsonBytes.toString(Charsets.UTF_8))
            val voicesJson = json.getJSONObject("voices")
            val voices = LinkedHashMap<String, Map<String, Entry>>(voicesJson.length())
            for (voice in voicesJson.keys()) {
                val filesJson = voicesJson.getJSONObject(voice).getJSONObject("files")
                val files = LinkedHashMap<String, Entry>(filesJson.length())
                for (name in filesJson.keys()) {
                    val f = filesJson.getJSONObject(name)
                    files[name] = Entry(f.getLong("size"), f.getString("sha256"))
                }
                voices[voice] = files
            }
            Catalog(json.optInt("version", 1), voices)
        }.getOrNull()
        if (parsed != null) catalog = parsed
        return parsed
    }

    /** Verified local copy or nothing; a failed or mismatched download deletes itself. */
    private fun ensureFile(context: Context, voice: String, name: String, entry: Entry): File? {
        val target = localFile(context, voice, name)
        if (target.isFile && target.length() == entry.sizeBytes) return target
        for (base in BASE_URLS) {
            val bytes = fetchBytes("$base$voice/$name") ?: continue
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val ok = bytes.size.toLong() == entry.sizeBytes &&
                digest.joinToString("") { "%02x".format(it) } == entry.sha256
            if (ok) {
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "$name.tmp")
                return runCatching {
                    tmp.writeBytes(bytes)
                    if (target.exists()) target.delete()
                    if (tmp.renameTo(target)) target else null
                }.getOrNull()
            }
        }
        runCatching { target.delete() }
        return null
    }

    private fun playInternal(context: Context, category: Category) {
        val style = style(context) ?: return
        val moment = when (category) {
            Category.GREETING -> CompanionPhrases.greetingFor(java.time.LocalTime.now(AppTimeZone.zone(context)).hour)
            Category.ENCOURAGE -> CompanionMoment.ENCOURAGE
            Category.ACHIEVE -> CompanionMoment.ACHIEVE
            Category.REMIND -> CompanionMoment.REMIND
            Category.ADHKAR -> CompanionMoment.ADHKAR
            Category.FOCUS_INVITE -> CompanionMoment.FOCUS_INVITE
        }
        val name = if (category == Category.GREETING) runCatching { StudyDb.get(context).userName() }.getOrNull() else null
        val text = CompanionPhrases.pick(moment, name, CompanionPhrases.indexFor(moment, java.time.LocalDate.now().toEpochDay().toInt()))
        if (CompanionSpeech.speak(context, text, style)) markPlayed(context, category)
    }

    /** يسمع المستخدم الصوت المختار فورًا من الإعدادات (لا يخضع للحدود اليومية). */
    fun preview(context: Context, style: CompanionVoiceStyle) {
        CompanionSpeech.speak(context.applicationContext, CompanionPhrases.render("مرحبًا{name}. هذا صوتي.", null), style)
    }
}

/** النطق بمحرك الجهاز المدمج (مجاني، بلا تسجيلات ولا نموذج إضافي ولا اتصال). */
internal object CompanionSpeech {
    private var tts: android.speech.tts.TextToSpeech? = null
    private var ready = false
    private var pending: Pair<String, CompanionVoiceStyle>? = null

    private fun apply(engine: android.speech.tts.TextToSpeech, style: CompanionVoiceStyle) {
        engine.setPitch(style.pitch)
        engine.setSpeechRate(style.rate)
        // نفضّل أصواتًا عربية مختلفة بين الولد والبنت إن وُجدت على الجهاز.
        val voices = runCatching { engine.voices?.filter { it.locale.language == "ar" }.orEmpty() }.getOrDefault(emptyList())
        val pick = voices.sortedBy { it.name }.let { list ->
            if (list.size >= 2) (if (style == CompanionVoiceStyle.BOY) list.first() else list.last()) else list.firstOrNull()
        }
        if (pick != null) runCatching { engine.voice = pick }
    }

    @Synchronized
    fun speak(context: Context, text: String, style: CompanionVoiceStyle): Boolean {
        if (text.isBlank() || CallAware.isInCall(context)) return false
        val app = context.applicationContext
        val engine = tts
        if (engine != null && ready) {
            apply(engine, style)
            engine.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "companion")
            return true
        }
        pending = text to style
        if (engine == null) {
            tts = android.speech.tts.TextToSpeech(app) { status ->
                synchronized(this) {
                    val e = tts ?: return@TextToSpeech
                    if (status != android.speech.tts.TextToSpeech.SUCCESS) { tts = null; pending = null; return@TextToSpeech }
                    val r = e.setLanguage(java.util.Locale("ar", "EG"))
                    if (r == android.speech.tts.TextToSpeech.LANG_MISSING_DATA || r == android.speech.tts.TextToSpeech.LANG_NOT_SUPPORTED) {
                        e.setLanguage(java.util.Locale("ar"))
                    }
                    ready = true
                    pending?.let { (t, st) ->
                        pending = null
                        if (!CallAware.isInCall(app)) { apply(e, st); e.speak(t, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "companion") }
                    }
                }
            }
        }
        return true
    }
}
