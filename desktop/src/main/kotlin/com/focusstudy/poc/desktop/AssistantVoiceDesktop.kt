package com.focusstudy.poc.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * النطق الصوتي لردود المساعد «منظم» على ويندوز (v36 — VOICE-REPLIES).
 *
 * قاعدة أحمد 2026-11-30 13:34: «والردود بتاعته تكون مكتوبة ومسموعة
 * مش مسموعة بس» — كل رد يظهر نصًا في المحادثة AND يُنطَق صوتيًا
 * عندما يكون الصوت مفعّلًا. النص لا يُحذَف أبدًا عند إيقاف الصوت.
 * نقطة الخنق الوحيدة هي [deliverAssistantReply]: أي رد يمرّ بها
 * يُحفَظ نصًا أولًا ثم يُنطَق — فلا يوجد مسار رد نصي فقط ولا مسار
 * صوتي فقط.
 *
 * ------------------------------------------------------------------
 * تقييم المحركات المجانية دون اتصال لنطق العربية على JVM/ويندوز
 * (قُرّر هنا قبل التنفيذ، كما طلبت المهمة):
 *
 * 1. **المُختار: محرك النطق المدمج في ويندوز SAPI 5** عبر جسر
 *    PowerShell صغير (`SAPI.SpVoice` COM) — [SapiPowerShellSpeechEngine].
 *    - مجاني: جزء من نظام ويندوز نفسه، بلا تثبيت وبلا مفتاح وبلا
 *      حساب وبلا أي مكتبة جديدة (لا اعتماد Gradle جديد إطلاقًا).
 *    - دون اتصال: الصوت يُركَّب محليًا على الجهاز؛ لا أي طلب شبكة
 *      من المساعد إطلاقًا (النص يُمرَّر عبر ملف مؤقت محلي، لا عبر
 *      وسيطات سطر أوامر قد تشوّه العربية).
 *    - صوت عربي حقيقي: ويندوز يوفّر صوتين عربيين مثبَّتين عبر
 *      «إضافة أصوات» — «Microsoft Naayf» (عربي سعودي، ذكوري) و
 *      «Microsoft Hoda» (عربي، أنثوي)، حسب جدول Microsoft الرسمي
 *      للغات والأصوات المدعومة (Appendix A). الجسر يختار أول صوت
 *      لغته عربية (معرّف اللغة الأساسي 0x01) من مخزن SAPI؛ وإن لم
 *      يوجد صوت عربي مثبَّت، لا يُنطَق الإنجليزيُّ النصَ العربيَّ
 *      أبدًا — بل يُسجَّل `SKIPPED_NO_ARABIC_VOICE` وتظهر للمستخدم
 *      رسالة صادقة بكيفية تثبيت صوت عربي (الإعدادات ← الوقت واللغة
 *      ← الكلام ← إضافة أصوات). جودة الصوت المسموعة تُثبَت على
 *      جهاز أحمد الحقيقي لاحقًا، لا على مشغّل CI (بلا صوت).
 *    - الترخيص: مكوّن من نظام ويندوز (SAPI 5.3/5.4 + PowerShell)،
 *      يُستخدَم ضمن ترخيص نظام التشغيل نفسه — لا ترخيص إضافي ولا
 *      مكوّن تابع لجهة خارجية.
 *    - لماذا PowerShell لا JNA/COM مباشر؟ كود COM عبر JNA كان
 *      سيحتاج `jna-platform` + استدعاء IDispatch يدويًا بلا جهاز
 *      ويندوز للاختبار عليه؛ جسر PowerShell سطران موثَّقان من
 *      Microsoft نفسها (`New-Object -ComObject SAPI.SpVoice` +
 *      `GetVoices("Language=...")` + `Speak(...)`)، وفشله نظيف
 *      (خروج غير صفري ← `FAILED`)، وإيقافه قتلُ العملية mid-speak.
 *
 * 2. **FreeTTS + MBROLA (مرفوض):** FreeTTS متوقف منذ 2009، ولا
 *    يملك صوتًا عربيًا أصلًا؛ أصوات MBROLA العربية ar1/ar2 موجودة
 *    فعلًا (مجانية للاستخدام غير التجاري، ليست مفتوحة المصدر) لكن
 *    MBROLA بلا تحويل نص-إلى-صوتيات للعربية — يحتاج وحدة تحويل
 *    تُبنى من الصفر (الحروف العربية ← رموز MBROLA اللاتينية) +
 *    ثنائي mbrola الخارجي + ملف بيانات الصوت، أي مشروع نطق كامل
 *    جديد بجودة diphone روبوتية، بلا أي طريقة للتحقق منه هنا.
 *
 * 3. **MaryTTS (مرفوض):** مفتوح المصدر وجافا خالص، لكن لا يملك
 *    صوتًا عربيًا موثّقًا (أصواته إنجليزي/ألماني/فرنسي/...)، وحجمه
 *    كبير (عشرات MB من أصوات)، فلا يحلّ مشكلة العربية أصلًا.
 *
 * 4. **eSpeak NG (احتياطي موثَّق، غير منفَّذ):** مفتوح المصدر
 *    (GPLv3)، صوت عربي `ar` موجود، دون اتصال — لكنه يحتاج تضمين
 *    ثنائي + بيانات (~15MB) في الـ MSI وتنزيلًا عند البناء، وجودة
 *    صوته formant روبوتية أضعف بكثير من صوتي ويندوز المدمجين.
 *    يُعاد النظر فيه فقط إن ثبت أن الصوت العربي المدمج غير متاح
 *    على جهاز أحمد ولا يمكن تثبيته.
 *
 * مكالمات هاتفية: لا هاتفية على سطح المكتب أصلًا (n/a) — لا يُحاكى
 * أي كتم أثناء مكالمة، ولا يُدَّعى ذلك في أي مكان.
 *
 * خصوصية سجل الاستدعاء: [DesktopVoiceRecord] عدّاد + وقت + نتيجة +
 * اسم صوت فقط — محتوى الرد لا يُسجَّل ولا يُحفَظ ولا يظهر في أي سجل
 * إطلاقًا (ولا في سجلات PowerShell: النص يمرّ عبر ملف مؤقت يُحذَف).
 */

// ------------------------------------------------------------- النتائج والسجل

/** نتيجة محاولة نطق واحدة — تُسجَّل في [DesktopVoiceRecord]، بلا نص. */
enum class DesktopVoiceOutcome {
    /** نُطِق الرد كاملًا بصوت عربي. */
    SPOKEN,
    /** الصوت مغلق من إعداد المستخدم — النص باقٍ، بلا نطق. */
    SKIPPED_DISABLED,
    /** ليس ويندوز (Linux/macOS في التطوير/CI) — لا محرك أصلًا. */
    SKIPPED_NOT_WINDOWS,
    /** ويندوز بلا أي صوت عربي مثبَّت — لا نطق بصوت إنجليزي أبدًا. */
    SKIPPED_NO_ARABIC_VOICE,
    /** بدأ النطق وفشل (أمر PowerShell خرج بخطأ أو قُتل). */
    FAILED,
}

/**
 * سجل استدعاء TTS القابل للملاحظة — للاختبار وللواجهة فقط:
 * عدد مرات محاولة النطق + وقت آخر محاولة + نتيجتها + اسم الصوت.
 * لا يحمل نص الرد إطلاقًا، ولا أي بيانات مستخدم.
 */
data class DesktopVoiceRecord(
    val count: Int = 0,
    val lastAtMillis: Long? = null,
    val lastOutcome: DesktopVoiceOutcome? = null,
    val lastVoiceName: String? = null,
)

/** حالة محرك الصوت كما تراها الواجهة. */
sealed class DesktopVoiceStatus {
    /** لم يُفحَص بعد (أول رد لم يُنطَق بعد). */
    object Unknown : DesktopVoiceStatus()
    /** جاهز: صوت عربي مثبَّت باسمه. */
    data class Ready(val voiceName: String) : DesktopVoiceStatus()
    /** ويندوز بلا صوت عربي مثبَّت. */
    object NoArabicVoice : DesktopVoiceStatus()
    /** ليس ويندوز. */
    object NotWindows : DesktopVoiceStatus()
}

// ------------------------------------------------------------- واجهة المحرك

/**
 * محرك نطق واحد — الفصل بين الواجهة والتنفيذ يتيح محركًا وهميًا
 * في الاختبارات، ومحرك SAPI حقيقيًا على ويندوز. كل الدوال لا ترمي
 * أبدًا (الفشل يُعاد كقيمة)، ولا تلمس الشبكة إطلاقًا.
 */
interface DesktopSpeechEngine {
    val isWindows: Boolean

    /** اسم أول صوت عربي مثبَّت، أو null إن لم يوجد. لا يرمي أبدًا. */
    fun probeArabicVoice(): String?

    /**
     * ينطق [text] متزامنًا (يحجب حتى ينتهي الصوت أو يُوقَف).
     * يعيد true إن اكتمل النطق، false إن فشل أو أُوقف. لا يرمي أبدًا.
     */
    fun speak(text: String): Boolean

    /** يوقف نطقًا جاريًا فورًا (إن وُجد). لا يرمي أبدًا. */
    fun stop()
}

// ------------------------------------------------------------- محرك SAPI

/**
 * محرك ويندوز المدمج SAPI 5 عبر PowerShell.
 *
 * يعمل هكذا: يُكتَب سكربت PowerShell صغير + نص الرد في ملفين
 * مؤقتين (UTF-8)، ثم يُشغَّل
 * `powershell.exe -NoProfile -NonInteractive -ExecutionPolicy Bypass -File <script> <textFile>`
 * في عملية خلفية. السكربت ينشئ `SAPI.SpVoice`، يختار أول صوت
 * لغته عربية، ينطقه متزامنًا، ويطبع `SPOKEN` عند الاكتمال أو
 * `NO_ARABIC_VOICE` عند غياب الصوت العربي. `stop()` يقتل العملية.
 *
 * لا وسيطات نصية على سطر الأوامر (العربية قد تتشوّه بترميز سطر
 * الأوامر)، ولا أي أمر شبكة في السكربت إطلاقًا — السكربت يلمس
 * COM المحلي والملف المؤقت فقط.
 */
class SapiPowerShellSpeechEngine(
    private val processStarter: (List<String>) -> Process = { ProcessBuilder(it).start() },
    private val probeTimeoutSeconds: Long = 20,
) : DesktopSpeechEngine {

    override val isWindows: Boolean =
        System.getProperty("os.name", "").contains("windows", ignoreCase = true)

    @Volatile
    private var currentProcess: Process? = null

    override fun probeArabicVoice(): String? {
        if (!isWindows) return null
        return runCatching {
            val script = createTempScript(buildProbeScript(), "monazzem-voice-probe-")
            try {
                val out = runPowerShell(script, emptyList(), probeTimeoutSeconds)
                parseProbeOutput(out)
            } finally {
                runCatching { script.delete() }
            }
        }.getOrNull()
    }

    override fun speak(text: String): Boolean {
        if (!isWindows || text.isBlank()) return false
        return runCatching {
            val textFile = createTempTextFile(text)
            val script = createTempScript(buildSpeakScript(), "monazzem-voice-speak-")
            try {
                val process = processStarter(powerShellCommand(script, listOf(textFile.absolutePath)))
                currentProcess = process
                val out = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
                val exitCode = process.waitFor()
                currentProcess = null
                exitCode == 0 && out.lines().any { it.trim() == "SPOKEN" }
            } finally {
                currentProcess = null
                runCatching { script.delete() }
                runCatching { textFile.delete() }
            }
        }.getOrDefault(false)
    }

    override fun stop() {
        runCatching { currentProcess?.destroy() }
        currentProcess = null
    }

    // ---------------------------------------------------------- أدوات داخلية

    private fun powerShellCommand(script: File, args: List<String>): List<String> =
        listOf(
            "powershell.exe", "-NoProfile", "-NonInteractive",
            "-ExecutionPolicy", "Bypass", "-File", script.absolutePath,
        ) + args

    /** يشغّل سكربت فحص (بلا ملف نص) ويعيد خرجه كاملًا، أو "" عند الفشل. */
    private fun runPowerShell(script: File, args: List<String>, timeoutSeconds: Long): String {
        return runCatching {
            val process = processStarter(powerShellCommand(script, args))
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                runCatching { process.destroy() }
                return@runCatching ""
            }
            process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        }.getOrDefault("")
    }

    private fun createTempScript(content: String, prefix: String): File {
        val file = File.createTempFile(prefix, ".ps1")
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    private fun createTempTextFile(text: String): File {
        val file = File.createTempFile("monazzem-voice-text-", ".txt")
        file.writeText(text, Charsets.UTF_8)
        return file
    }

    companion object {
        /**
         * سكربت الفحص: يطبع `VOICE:<اسم الصوت>` لأول صوت عربي في
         * مخزن SAPI، أو `NO_ARABIC_VOICE`. العربية تُعرَف بمعرّف
         * لغتها الأساسي 0x01 (كل اللهجات العربية xx01)، مع احتياطي
         * بمطابقة الوصف «Arabic» إن غابت سمة اللغة.
         */
        fun buildProbeScript(): String = buildString {
            appendLine("\$ErrorActionPreference = 'Stop'")
            appendLine("[Console]::OutputEncoding = [System.Text.Encoding]::UTF8")
            appendLine("\$v = New-Object -ComObject SAPI.SpVoice")
            appendLine("foreach (\$t in \$v.GetVoices()) {")
            appendLine("  \$lang = 0")
            appendLine("  \$ok = [int]::TryParse(\$t.GetAttributeString('Language'), [System.Globalization.NumberStyles]::HexNumber, [System.Globalization.CultureInfo]::InvariantCulture, [ref]\$lang)")
            appendLine("  \$desc = \$t.GetDescription()")
            appendLine("  if ((\$ok -and ((\$lang -band 0x3FF) -eq 1)) -or (\$desc -match 'Arabic')) { Write-Output ('VOICE:' + \$desc); exit 0 }")
            appendLine("}")
            appendLine("Write-Output 'NO_ARABIC_VOICE'")
            appendLine("exit 0")
        }

        /**
         * سكربت النطق: يقرأ النص من ملف (`$args[0]`)، يختار أول
         * صوت عربي، ينطقه متزامنًا، ويطبع `SPOKEN`. بلا صوت عربي
         * يطبع `NO_ARABIC_VOICE` ويخرج بالكود 2 — ولا ينطق أبدًا
         * بصوت غير عربي.
         */
        fun buildSpeakScript(): String = buildString {
            appendLine("\$ErrorActionPreference = 'Stop'")
            appendLine("[Console]::OutputEncoding = [System.Text.Encoding]::UTF8")
            appendLine("\$text = [System.IO.File]::ReadAllText(\$args[0], [System.Text.Encoding]::UTF8)")
            appendLine("if ([string]::IsNullOrWhiteSpace(\$text)) { exit 0 }")
            appendLine("\$v = New-Object -ComObject SAPI.SpVoice")
            appendLine("\$arabic = \$null")
            appendLine("foreach (\$t in \$v.GetVoices()) {")
            appendLine("  \$lang = 0")
            appendLine("  \$ok = [int]::TryParse(\$t.GetAttributeString('Language'), [System.Globalization.NumberStyles]::HexNumber, [System.Globalization.CultureInfo]::InvariantCulture, [ref]\$lang)")
            appendLine("  \$desc = \$t.GetDescription()")
            appendLine("  if ((\$ok -and ((\$lang -band 0x3FF) -eq 1)) -or (\$desc -match 'Arabic')) { \$arabic = \$t; break }")
            appendLine("}")
            appendLine("if (\$null -eq \$arabic) { Write-Output 'NO_ARABIC_VOICE'; exit 2 }")
            appendLine("\$v.Voice = \$arabic")
            appendLine("Write-Output ('VOICE:' + \$arabic.GetDescription())")
            appendLine("[void]\$v.Speak(\$text)")
            appendLine("Write-Output 'SPOKEN'")
            appendLine("exit 0")
        }

        /** يحلّل خرج الفحص: `VOICE:<الاسم>` ← الاسم، وإلا null. */
        fun parseProbeOutput(output: String): String? {
            val line = output.lines().firstOrNull { it.trim().startsWith("VOICE:") } ?: return null
            return line.substringAfter("VOICE:").trim().ifBlank { null }
        }
    }
}

// ------------------------------------------------------------- المتحكم

/**
 * متحكم صوت المساعد على ويندوز — يملك إعداد التشغيل/الإيقاف
 * (محفوظ في `assistant.properties`، افتراضيًا يعمل)، وحالة النطق
 * الحية (للواجهة ولحالة الرفيق SPEAKING)، وسجل الاستدعاء.
 *
 * النطق يعمل في خيط خلفية واحد (خيط daemon) حتى لا يجمّد الواجهة
 * أثناء الكلام؛ إرسال رد جديد يوقف النطق الجاري أولًا.
 * لا مكالمات هاتفية على سطح المكتب — لا كتم تلقائي من أي نوع.
 */
class DesktopVoiceController(
    private val engine: DesktopSpeechEngine,
    private val store: AssistantDesktopStore,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val background: (Runnable) -> Unit = { task ->
        Thread(task, "monazzem-voice").apply { isDaemon = true }.start()
    },
) {
    private val _speaking = MutableStateFlow(false)
    /** true أثناء نطق رد فعليًا — تقوده الواجهة وحالة الرفيق. */
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private val _speakReplies = MutableStateFlow(store.speakReplies())
    /** إعداد الصوت الحالي (افتراضيًا يعمل). */
    val speakReplies: StateFlow<Boolean> = _speakReplies.asStateFlow()

    private val _status = MutableStateFlow<DesktopVoiceStatus>(DesktopVoiceStatus.Unknown)
    val status: StateFlow<DesktopVoiceStatus> = _status.asStateFlow()

    private val _record = MutableStateFlow(DesktopVoiceRecord())
    /** سجل الاستدعاء — عدّاد/وقت/نتيجة/اسم صوت فقط، بلا نص رد. */
    val record: StateFlow<DesktopVoiceRecord> = _record.asStateFlow()

    /** اسم الصوت العربي بعد أول فحص ناجح — يُعاد فحصه عند كل رد إن لم يوجد. */
    @Volatile
    private var cachedVoiceName: String? = null

    /** يبدّل إعداد الصوت ويحفظه فورًا؛ الإيقاف يقطع نطقًا جاريًا. */
    fun setSpeakReplies(enabled: Boolean) {
        store.setSpeakReplies(enabled)
        _speakReplies.value = enabled
        if (!enabled) stop()
    }

    /** يفحص توفر صوت عربي في الخلفية ويحدّث [status] (بلا نطق). */
    fun refreshStatus() {
        if (!engine.isWindows) {
            _status.value = DesktopVoiceStatus.NotWindows
            return
        }
        background(Runnable {
            val voice = engine.probeArabicVoice()
            cachedVoiceName = voice
            _status.value = if (voice != null) DesktopVoiceStatus.Ready(voice)
            else DesktopVoiceStatus.NoArabicVoice
        })
    }

    /**
     * ينطق [text] إن كان الصوت مفعّلًا والمحرك متاحًا — في الخلفية.
     * كل محاولة تُسجَّل في [record] (عدّاد/وقت/نتيجة فقط).
     * نص فارغ لا يُسجَّل ولا يُنطَق. الرد الجديد يوقف السابق.
     */
    fun speakReply(text: String) {
        if (text.isBlank()) return
        if (!_speakReplies.value) {
            note(DesktopVoiceOutcome.SKIPPED_DISABLED, null)
            return
        }
        if (!engine.isWindows) {
            _status.value = DesktopVoiceStatus.NotWindows
            note(DesktopVoiceOutcome.SKIPPED_NOT_WINDOWS, null)
            return
        }
        stop()
        background(Runnable {
            _speaking.value = true
            try {
                val voiceName = cachedVoiceName ?: engine.probeArabicVoice().also { cachedVoiceName = it }
                if (voiceName == null) {
                    _status.value = DesktopVoiceStatus.NoArabicVoice
                    note(DesktopVoiceOutcome.SKIPPED_NO_ARABIC_VOICE, null)
                    return@Runnable
                }
                _status.value = DesktopVoiceStatus.Ready(voiceName)
                val ok = engine.speak(text)
                note(if (ok) DesktopVoiceOutcome.SPOKEN else DesktopVoiceOutcome.FAILED, voiceName)
            } finally {
                _speaking.value = false
            }
        })
    }

    /** يوقف نطقًا جاريًا فورًا. */
    fun stop() {
        runCatching { engine.stop() }
        _speaking.value = false
    }

    private fun note(outcome: DesktopVoiceOutcome, voiceName: String?) {
        _record.update { prev ->
            prev.copy(
                count = prev.count + 1,
                lastAtMillis = nowMillis(),
                lastOutcome = outcome,
                lastVoiceName = voiceName ?: prev.lastVoiceName,
            )
        }
    }
}

/**
 * نقطة الخنق الوحيدة لتسليم رد مساعد: تُحفَظ الرسالة نصًا في
 * السجل أولًا (فالنص موجود دائمًا حتى لو تعذّر النطق)، ثم يُنطَق
 * الرد عبر [voice]. كل مسار رد في الواجهة يجب أن يمرّ من هنا —
 * فلا يوجد رد نصي بلا محاولة نطق، ولا نطق بلا نص محفوظ.
 */
fun deliverAssistantReply(
    reply: AssistantDesktopReply,
    store: AssistantDesktopStore,
    voice: DesktopVoiceController,
) {
    store.appendHistory("assistant", reply.text)
    voice.speakReply(reply.text)
}
