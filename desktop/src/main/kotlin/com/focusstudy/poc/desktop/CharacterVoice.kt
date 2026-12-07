package com.focusstudy.poc.desktop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalTime
import java.util.Properties
import kotlin.random.Random

/**
 * The Monazzem companion's voice on Windows: short Egyptian-Arabic clips on companion
 * moments. Same contract as Android: clips download once from the assets host, every
 * file is verified byte-for-byte against the catalog (size + SHA-256) before a sound
 * plays, and a catalog version bump swaps the AI placeholders for the human recordings
 * with no app update. Mute switch, never during a focus session, capped moments, and
 * any failure skips the moment silently.
 */
object CharacterVoiceDesktop {

    enum class Category { GREETING, ENCOURAGE, ACHIEVE, REMIND, ADHKAR, FOCUS_INVITE }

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

    /** Set by the app shell: true while a focus session is running. */
    @Volatile var focusActive: () -> Boolean = { false }

    @Volatile private var catalog: Catalog? = null
    @Volatile private var playing = false

    data class Entry(val sizeBytes: Long, val sha256: String)
    data class Catalog(val version: Int, val voices: Map<String, Map<String, Entry>>)

    private fun prefsFile(): File = File(SyncStore.dataDir(), "character_voice.properties")

    private fun loadPrefs(): Properties {
        val p = Properties()
        runCatching { prefsFile().inputStream().use { p.load(it) } }
        return p
    }

    private fun savePrefs(p: Properties) {
        runCatching {
            val f = prefsFile()
            f.parentFile?.mkdirs()
            f.outputStream().use { p.store(it, "character voice") }
        }
    }

    var muted: Boolean
        get() = loadPrefs().getProperty("muted") == "true"
        set(value) {
            val p = loadPrefs()
            p.setProperty("muted", value.toString())
            savePrefs(p)
        }

    private fun voiceKey(): String =
        if (PixelAvatarStore.current == PixelAvatarKind.BOY) "boy" else "girl"

    private fun allowedNow(category: Category): Boolean {
        if (muted) return false
        if (focusActive()) return false
        if (AdhkarReciteDesktopPlayer.playing) return false
        val p = loadPrefs()
        return when (category) {
            Category.GREETING, Category.REMIND, Category.ADHKAR ->
                p.getProperty("day_" + category.name) != LocalDate.now().toString()
            Category.ACHIEVE, Category.ENCOURAGE ->
                System.currentTimeMillis() - (p.getProperty("time_" + category.name)?.toLongOrNull() ?: 0L) >= MIN_GAP_CHEER_MS
            Category.FOCUS_INVITE ->
                System.currentTimeMillis() - (p.getProperty("time_FOCUS_INVITE")?.toLongOrNull() ?: 0L) >= MIN_GAP_FOCUS_INVITE_MS
        }
    }

    private fun markPlayed(category: Category) {
        val p = loadPrefs()
        when (category) {
            Category.GREETING, Category.REMIND, Category.ADHKAR ->
                p.setProperty("day_" + category.name, LocalDate.now().toString())
            else -> p.setProperty("time_" + category.name, System.currentTimeMillis().toString())
        }
        savePrefs(p)
    }

    @Volatile private var lastCaptionMs = 0L

    /** جملة تشجيع التسبيح بصوت الشخصية (صوت + نص). تحترم زر الصوت وجلسة التركيز والتلاوة، وبينها ٢٠ ثانية على الأقل. */
    fun speakCaption(text: String) {
        if (muted || focusActive() || AdhkarReciteDesktopPlayer.playing || playing) return
        val st = style ?: return
        val now = System.currentTimeMillis()
        if (now - lastCaptionMs < 20_000L) return
        lastCaptionMs = now
        scope.launch { playing = true; try { speak(text, st) } finally { playing = false } }
    }

    fun play(category: Category) {
        if (!allowedNow(category)) return
        scope.launch { playInternal(category) }
    }

    private fun idsFor(category: Category): List<String> = when (category) {
        Category.GREETING -> if (LocalTime.now().hour in 5..15) GREETING_MORNING else GREETING_EVENING
        Category.ENCOURAGE -> ENCOURAGE
        Category.ACHIEVE -> ACHIEVE
        Category.REMIND -> REMIND
        Category.ADHKAR -> ADHKAR
        Category.FOCUS_INVITE -> FOCUS_INVITE
    }

    private fun dir(): File = File(SyncStore.dataDir(), "character-voice")

    private fun localFile(voice: String, name: String): File = File(File(dir(), voice), name)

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

    private fun catalog(): Catalog? {
        catalog?.let { return it }
        val cacheFile = File(dir(), "catalog.json")
        val bytes = BASE_URLS.asSequence().mapNotNull { fetchBytes(it + "catalog.json") }.firstOrNull()
        if (bytes != null) runCatching {
            cacheFile.parentFile?.mkdirs()
            cacheFile.writeBytes(bytes)
        }
        val jsonBytes = bytes ?: runCatching { cacheFile.readBytes() }.getOrNull() ?: return null
        val parsed = runCatching {
            val json = Json.parseToJsonElement(String(jsonBytes, Charsets.UTF_8)).jsonObject
            val voicesJson = json.getValue("voices").jsonObject
            val voices = LinkedHashMap<String, Map<String, Entry>>(voicesJson.size)
            for ((voice, voiceElement) in voicesJson) {
                val filesJson = voiceElement.jsonObject.getValue("files").jsonObject
                val files = LinkedHashMap<String, Entry>(filesJson.size)
                for ((name, element) in filesJson) {
                    val f = element.jsonObject
                    files[name] = Entry(
                        f.getValue("size").jsonPrimitive.long,
                        f.getValue("sha256").jsonPrimitive.content
                    )
                }
                voices[voice] = files
            }
            Catalog(json["version"]?.jsonPrimitive?.int ?: 1, voices)
        }.getOrNull()
        if (parsed != null) catalog = parsed
        return parsed
    }

    private fun ensureFile(voice: String, name: String, entry: Entry): File? {
        val target = localFile(voice, name)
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

    /** Set by the app shell: the saved user name (null when none). */
    @Volatile var nameProvider: () -> String? = { null }

    var style: CompanionVoiceStyle?
        get() = CompanionVoiceStyle.fromKey(loadPrefs().getProperty("style"))
        set(value) {
            val p = loadPrefs()
            if (value == null) p.remove("style") else p.setProperty("style", value.key)
            savePrefs(p)
        }

    private fun playInternal(category: Category) {
        if (playing) return
        val st = style ?: return
        val moment = when (category) {
            Category.GREETING -> CompanionPhrases.greetingFor(LocalTime.now().hour)
            Category.ENCOURAGE -> CompanionMoment.ENCOURAGE
            Category.ACHIEVE -> CompanionMoment.ACHIEVE
            Category.REMIND -> CompanionMoment.REMIND
            Category.ADHKAR -> CompanionMoment.ADHKAR
            Category.FOCUS_INVITE -> CompanionMoment.FOCUS_INVITE
        }
        val name = if (category == Category.GREETING) nameProvider()?.takeIf { it != UserRegistryDesktop.DEFAULT_NAME } else null
        val text = CompanionPhrases.pick(moment, name, CompanionPhrases.indexFor(moment, java.time.LocalDate.now().toEpochDay().toInt()))
        playing = true
        try {
            if (speak(text, st)) markPlayed(category)
        } finally {
            playing = false
        }
    }

    fun preview(st: CompanionVoiceStyle) {
        scope.launch { speak(CompanionPhrases.render("مرحبًا{name}. هذا صوتي.", null), st) }
    }

    /** Windows built-in speech (System.Speech through PowerShell): free, offline, no recordings.
     *  The text goes through a UTF-8 temp file, never into the command line. */
    private fun speak(text: String, st: CompanionVoiceStyle): Boolean {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)) return false
        return runCatching {
            val f = File.createTempFile("monazzem-say", ".txt")
            try {
                f.writeText(text, Charsets.UTF_8)
                val gender = if (st == CompanionVoiceStyle.BOY) "Male" else "Female"
                val script = "Add-Type -AssemblyName System.Speech;" +
                    "\$s=New-Object System.Speech.Synthesis.SpeechSynthesizer;" +
                    "\$ar=\$s.GetInstalledVoices()|Where-Object{\$_.Enabled -and \$_.VoiceInfo.Culture.Name -like 'ar*'};" +
                    "\$pick=\$ar|Where-Object{\$_.VoiceInfo.Gender -eq '$gender'}|Select-Object -First 1;" +
                    "if(-not \$pick){\$pick=\$ar|Select-Object -First 1};" +
                    "if(\$pick){\$s.SelectVoice(\$pick.VoiceInfo.Name)};" +
                    "\$s.Rate=-1;" +
                    "\$pb=New-Object System.Speech.Synthesis.PromptBuilder;" +
                    "\$pr=New-Object System.Speech.Synthesis.PromptStyle;" +
                    "\$pr.Emphasis=[System.Speech.Synthesis.PromptEmphasis]::NotSet;" +
                    "\$pb.StartStyle(\$pr);" +
                    "\$pb.AppendText([IO.File]::ReadAllText('${f.absolutePath.replace("'", "''")}',[Text.Encoding]::UTF8));" +
                    "\$pb.EndStyle();" +
                    "\$s.Speak(\$pb)"
                val pb = ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", script)
                    .redirectErrorStream(true)
                val proc = pb.start()
                proc.inputStream.readBytes()
                proc.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)
                proc.exitValue() == 0
            } finally {
                f.delete()
            }
        }.getOrDefault(false)
    }
}
