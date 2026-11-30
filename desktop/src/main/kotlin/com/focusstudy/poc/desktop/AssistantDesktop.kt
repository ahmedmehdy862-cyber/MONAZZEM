package com.focusstudy.poc.desktop

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * المساعد «منظم» على ويندوز — نواة المساعد وواجهة المحادثة فقط.
 *
 * منقول من نواة أندرويد (AssistantEngine + AssistantScreen) بنفس القواعد:
 * فهم عربي حرّ مبسّط (أوامر صياغتها محدودة ومعلنة)، قراءة بيانات التطبيق
 * الحقيقية، تنفيذ حقيقي (لا نجاح وهمي — الفشل يُقال صراحةً)، وتأكيد قبل
 * أي إجراء حساس (الحذف دائمًا بتأكيد). الذاكرة والتعلّم محليان فقط
 * (ملف في مجلد بيانات التطبيق؛ لا تُرفع ولا تُزامَن أبدًا).
 *
 * ما ليس هنا عمدًا (مسار المساعد المنفصل): النموذج ثلاثي الأبعاد
 * (SceneView/Filament أندرويد فقط) — ويندوز يعرض رفيقًا ثنائي
 * الأبعاد متحركًا (المرحلة 6، AssistantCharacterDesktop.kt) بنفس
 * آلة الحالات، ويُقال ذلك صراحةً في الواجهة. ولا مزود ذكاء خارجي —
 * الواجهة فقط، بلا أي إرسال بيانات خارج الجهاز.
 */
@Serializable
data class DesktopLearnedFact(val key: String, val value: String, val at: Long = System.currentTimeMillis())

@Serializable
data class DesktopChatMessage(val role: String, val text: String, val at: Long = System.currentTimeMillis())

sealed class AssistantDesktopAction {
    data class AddedTask(val title: String) : AssistantDesktopAction()
    data class CompletedTask(val title: String) : AssistantDesktopAction()
    data class DeletedTask(val title: String) : AssistantDesktopAction()
    data class LoggedWird(val pages: Int) : AssistantDesktopAction()
    data class LoggedMood(val value: Int) : AssistantDesktopAction()
    data class HabitDone(val name: String) : AssistantDesktopAction()
    data class StartedFocus(val minutes: Int) : AssistantDesktopAction()
    data class OpenSection(val screen: Screen) : AssistantDesktopAction()
}

data class AssistantDesktopReply(
    val text: String,
    val actions: List<AssistantDesktopAction> = emptyList(),
    /** سؤال تأكيد معلّق: الإجراء لا ينفَّذ إلا بعد «نعم». */
    val pendingConfirmation: String? = null,
)

enum class AssistantDesktopState { IDLE, THINKING }

class AssistantDesktopStore(private val store: DesktopPropsStore) {
    private val json = Json { ignoreUnknownKeys = true }

    fun facts(): List<DesktopLearnedFact> = runCatching {
        json.decodeFromString<List<DesktopLearnedFact>>(store.get("facts", "[]") ?: "[]")
    }.getOrDefault(emptyList())

    fun learn(key: String, value: String) {
        // التعقيم قبل الحفظ: حقيقة متعلَّمة قد تحمل سرًا كتبه المستخدم.
        val cleanKey = AssistantHistorySanitizerDesktop.sanitize(key)
        val cleanValue = AssistantHistorySanitizerDesktop.sanitize(value)
        val updated = (facts().filter { it.key != cleanKey } + DesktopLearnedFact(cleanKey, cleanValue)).takeLast(100)
        store.put("facts", json.encodeToString(updated))
    }

    fun forget(key: String) {
        val updated = facts().filter { it.key != key }
        store.put("facts", json.encodeToString(updated))
    }

    fun clearFacts() = store.put("facts", "[]")

    fun history(): List<DesktopChatMessage> = runCatching {
        json.decodeFromString<List<DesktopChatMessage>>(store.get("history", "[]") ?: "[]")
    }.getOrDefault(emptyList())

    fun appendHistory(role: String, text: String) {
        // نقطة الخنق الوحيدة للحفظ: التعقيم قبل أي كتابة (DESK-SEC-1)،
        // وقصّ دفاعي لرسائل المستخدم عند حد المحادثة (DESK-SEC-2).
        // ردود المساعد نفسها لا تُقصّ — قد تتجاوز الحد شرعًا (قائمة مهام).
        val clean = AssistantHistorySanitizerDesktop.sanitize(text)
        val capped = if (role == "user") clean.take(AssistantChatLimits.MAX_CHAT_CHARS) else clean
        val updated = (history() + DesktopChatMessage(role, capped)).takeLast(100)
        store.put("history", json.encodeToString(updated))
    }

    fun clearHistory() = store.put("history", "[]")

    /**
     * إعداد نطق الردود (VOICE-REPLIES): افتراضيًا يعمل (true).
     * يُحفَظ في الملف نفسه؛ إيقافه يوقف النطق فقط — النص باقٍ دائمًا.
     */
    fun speakReplies(): Boolean = store.getBoolean("voice.speak_replies", true)

    fun setSpeakReplies(enabled: Boolean) = store.put("voice.speak_replies", enabled.toString())

    companion object {
        fun default(dataDir: File): AssistantDesktopStore =
            AssistantDesktopStore(DesktopPropsStore(File(dataDir, "assistant.properties")))
    }
}

/** تطبيع عربي — نفس قواعد أندرويد: إزالة التشكيل والتطويل وتوحيد الألف والياء والتاء. */
fun normalizeArabicDesktop(text: String): String {
    val sb = StringBuilder()
    for (ch in text) {
        when (ch) {
            'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
            'ة' -> sb.append('ه')
            'ى' -> sb.append('ي')
            'ـ' -> { /* تطويل يُحذف */ }
            in 'ً'..'ْ', 'ٰ', 'ۖ', 'ۗ', 'ۘ', 'ۙ', 'ۚ', 'ۛ', 'ۜ' -> { /* تشكيل يُحذف */ }
            else -> sb.append(ch)
        }
    }
    return sb.toString().trim().replace(Regex("\\s+"), " ")
}

class AssistantDesktopEngine(
    private val repo: DesktopRepository,
    private val store: AssistantDesktopStore,
    private val focusTimer: FocusTimer,
) {
    private var pendingDeleteTitle: String? = null
    /** تأكيد معلّق لمسح كل بيانات المساعد («انسي كل شيء» — DESK-SEC-3). */
    private var pendingWipeAll: Boolean = false

    fun suggestions(today: String): List<String> {
        val tasks = repo.tasks().filter { !it.isDone }
        val habitsUndone = repo.habits().count { today !in repo.habitDoneDays(it.id, today) }
        val wirdDone = repo.wirdLogged(today)
        return buildList {
            if (tasks.isNotEmpty()) add("ما هي مهامي اليوم؟")
            if (!wirdDone) add("سجّل ورد اليوم")
            if (habitsUndone > 0) add("ما العادات المتبقية اليوم؟")
            add("ابدأ جلسة تركيز 25 دقيقة")
            add("كيف كان مزاجي هذا الأسبوع؟")
        }
    }

    fun respond(rawInput: String, today: String): AssistantDesktopReply {
        // حد الطول (DESK-SEC-2): يُرفَض الإدخال الطويل قبل أي تنفيذ.
        AssistantChatLimits.validateChatInput(rawInput)?.let { reason ->
            return AssistantDesktopReply(reason)
        }
        val input = normalizeArabicDesktop(rawInput)
        if (input.isBlank()) return AssistantDesktopReply("اكتب طلبك — مثال: «أضف مهمة مذاكرة رياضيات 30 دقيقة».")

        // تأكيد معلّق: «نعم» تنفّذ الحذف، أي شيء آخر يلغيه.
        pendingDeleteTitle?.let { title ->
            pendingDeleteTitle = null
            return if (input == "نعم" || input == "ايوه" || input == "موافق" || input == "تاكيد") {
                val task = repo.tasks().firstOrNull { normalizeArabicDesktop(it.title) == normalizeArabicDesktop(title) }
                if (task == null) AssistantDesktopReply("لم أجد مهمة بهذا الاسم لأحذفها.")
                else {
                    repo.deleteTask(task.id)
                    AssistantDesktopReply("حذفت المهمة «${task.title}».", listOf(AssistantDesktopAction.DeletedTask(task.title)))
                }
            } else {
                AssistantDesktopReply("ألغيت الحذف — المهمة «$title» باقية كما هي.")
            }
        }

        // تأكيد معلّق لمسح كل شيء: «نعم» تمسح فعلًا، أي شيء آخر يلغي.
        if (pendingWipeAll) {
            pendingWipeAll = false
            return if (input == "نعم" || input == "ايوه" || input == "موافق" || input == "تاكيد") {
                store.clearFacts()
                store.clearHistory()
                AssistantDesktopReply("مسحت كل ما تعلمته وسجل المحادثة.")
            } else {
                AssistantDesktopReply("ألغيت المسح — بيانات المساعد باقية كما هي.")
            }
        }

        // تعلّم صريح: «تذكّر أن ...»
        if (input.startsWith("تذكر ان ") || input.startsWith("تذكر أن ")) {
            val rest = input.removePrefix("تذكر ان ").removePrefix("تذكر أن ").trim()
            val eq = rest.indexOfAny(charArrayOf('=', ':'))
            val (key, value) = if (eq > 0) rest.substring(0, eq).trim() to rest.substring(eq + 1).trim()
            else "ملاحظه" to rest
            if (value.isBlank()) return AssistantDesktopReply("ماذا أتذكر بالضبط؟ اكتب مثل: «تذكّر أن موعدي المهم يوم الخميس».")
            // التعقيم قبل الحفظ وقبل الرد نفسه — فلا يظهر السر حتى على الشاشة.
            val cleanKey = AssistantHistorySanitizerDesktop.sanitize(key)
            val cleanValue = AssistantHistorySanitizerDesktop.sanitize(value)
            store.learn(cleanKey, cleanValue)
            return AssistantDesktopReply("حفظتها: $cleanKey — $cleanValue. تبقى على هذا الجهاز فقط، ويمكنك مسحها من الإعدادات.")
        }
        if (input == "انسي كل شيء" || input == "امسح ذاكرتك") {
            // لا مسح صامت (DESK-SEC-3): تأكيد أولًا، والمسح لا يتم إلا
            // بعد «نعم» صريحة في الرسالة التالية.
            pendingWipeAll = true
            return AssistantDesktopReply("هل أنت متأكد أنك تريد مسح كل بيانات المساعد — كل ما تعلمته وسجل المحادثة نهائيًا؟ اكتب «نعم» للتأكيد أو أي شيء آخر للإلغاء.")
        }

        // إضافة مهمة: «أضف مهمة X [N دقيقة]» — العنوان من النص الأصلي
        // (بلا تطبيع) حتى لا يفقد التشكيل/التاء المربوطة في العنوان المحفوظ.
        if (input.startsWith("اضف مهمه ") || input.startsWith("اضف مهمة ")) {
            val raw = rawInput.trim()
            val restRaw = raw.removePrefix("أضف مهمة ").removePrefix("أضف مهمه ").trim()
            val minutes = Regex("(\\d+)\\s*دقيقه").find(input)?.groupValues?.get(1)?.toIntOrNull() ?: 25
            val title = restRaw.replace(Regex("\\s*\\d+\\s*دقيقة\\s*"), "").trim()
            if (title.isBlank()) return AssistantDesktopReply("ما عنوان المهمة؟")
            repo.addTask(title, minutes.coerceIn(1, 720))
            return AssistantDesktopReply(
                "أضفت المهمة «$title» ($minutes دقيقة).",
                listOf(AssistantDesktopAction.AddedTask(title)),
            )
        }

        // إكمال مهمة: «أكمل مهمة X» / «خلصت مهمة X»
        val completeMatch = Regex("^(اكمل|خلصت|انهيت|أكملت)\\s+(مهمه|مهمة)\\s+(.+)$").find(input)
        if (completeMatch != null) {
            val title = completeMatch.groupValues[3].trim()
            val task = repo.tasks().firstOrNull {
                normalizeArabicDesktop(it.title).contains(normalizeArabicDesktop(title))
            }
            if (task == null) return AssistantDesktopReply("لم أجد مهمة تطابق «$title». جرّب عرض المهام أولًا.")
            repo.setTaskDone(task.id, true)
            return AssistantDesktopReply(
                "أحسنت! أكملت «${task.title}».",
                listOf(AssistantDesktopAction.CompletedTask(task.title)),
            )
        }

        // حذف مهمة — بتأكيد دائمًا.
        val deleteMatch = Regex("^احذف\\s+(مهمه|مهمة)\\s+(.+)$").find(input)
        if (deleteMatch != null) {
            val title = deleteMatch.groupValues[2].trim()
            val task = repo.tasks().firstOrNull {
                normalizeArabicDesktop(it.title).contains(normalizeArabicDesktop(title))
            } ?: return AssistantDesktopReply("لم أجد مهمة تطابق «$title».")
            pendingDeleteTitle = task.title
            return AssistantDesktopReply(
                "هل أنت متأكد من حذف المهمة «${task.title}» نهائيًا؟ اكتب «نعم» للتأكيد أو أي شيء آخر للإلغاء.",
                pendingConfirmation = task.title,
            )
        }

        // ورد اليوم
        if (input.contains("سجل ورد اليوم") || input.contains("سجل الورد")) {
            if (repo.wirdLogged(today)) return AssistantDesktopReply("سجّلت ورد اليوم بالفعل ✓.")
            val settings = repo.wirdSettings()
            repo.logWird(today, settings.pagesPerDay, settings.surah)
            return AssistantDesktopReply(
                "سجّلت ورد اليوم (${settings.pagesPerDay} صفحات من سورة ${settings.surah}). تقبّل الله.",
                listOf(AssistantDesktopAction.LoggedWird(settings.pagesPerDay)),
            )
        }

        // مزاج: «مزاجي اليوم جيد / 4»
        val moodMatch = Regex("مزاجي.*?(ممتاز|جيد|عادي|سيئ جدا|سيئ)").find(input)
            ?: Regex("مزاجي.*?(\\d)").find(input)
        if (moodMatch != null) {
            val value = when (moodMatch.groupValues[1]) {
                "ممتاز" -> 5
                "جيد" -> 4
                "عادي" -> 3
                "سيئ" -> 2
                "سيئ جدا" -> 1
                else -> moodMatch.groupValues[1].toIntOrNull()?.coerceIn(1, 5)
            } ?: return AssistantDesktopReply("قيّم مزاجك من 1 إلى 5.")
            repo.logMood(today, value)
            return AssistantDesktopReply(
                "سجّلت مزاج اليوم: $value/5.",
                listOf(AssistantDesktopAction.LoggedMood(value)),
            )
        }

        // عادة: «سجلت عادة X» / «عملت عادة X»
        val habitMatch = Regex("^(سجلت|عملت|خلصت)\\s+(عاده|عادة)\\s+(.+)$").find(input)
        if (habitMatch != null) {
            val name = habitMatch.groupValues[3].trim()
            val habit = repo.habits().firstOrNull {
                normalizeArabicDesktop(it.name).contains(normalizeArabicDesktop(name))
            } ?: return AssistantDesktopReply("لم أجد عادة تطابق «$name».")
            repo.setHabitDone(habit.id, today, true)
            return AssistantDesktopReply(
                "سجّلت عادة «${habit.name}» اليوم ✓.",
                listOf(AssistantDesktopAction.HabitDone(habit.name)),
            )
        }

        // تركيز: «ابدأ جلسة تركيز [N دقيقة]»
        if (input.contains("ابدأ جلسه تركيز") || input.contains("ابدأ جلسة تركيز") || input.contains("جلسه تركيز")) {
            val minutes = Regex("(\\d+)\\s*دقيقه").find(input)?.groupValues?.get(1)?.toIntOrNull() ?: 25
            focusTimer.setMinutes(minutes.coerceIn(1, 240))
            focusTimer.start()
            return AssistantDesktopReply(
                "بدأت جلسة تركيز $minutes دقيقة. بالتوفيق — سأذكّرك عند انتهائها.",
                listOf(AssistantDesktopAction.StartedFocus(minutes)),
            )
        }

        // استعلامات القراءة
        if (input.contains("مهامي اليوم") || input.contains("ما هي مهامي") || input.contains("مهامي")) {
            val tasks = repo.tasks().filter { !it.isDone }
            if (tasks.isEmpty()) return AssistantDesktopReply("لا توجد مهام نشطة — يومك خالٍ، أو أضف مهمة جديدة.")
            val lines = tasks.take(10).joinToString("\n") { "• ${it.title} (${it.plannedMinutes} دقيقة)" }
            return AssistantDesktopReply("مهامك النشطة (${tasks.size}):\n$lines")
        }
        if (input.contains("العادات المتبقيه") || input.contains("العادات")) {
            val pending = repo.habits().filter { today !in repo.habitDoneDays(it.id, today) }
            if (pending.isEmpty()) return AssistantDesktopReply("كل عادات اليوم مسجّلة ✓ — أحسنت.")
            return AssistantDesktopReply("العادات المتبقية اليوم:\n" + pending.joinToString("\n") { "• ${it.name}" })
        }
        if (input.contains("مزاجي هذا الاسبوع") || input.contains("مزاجي هذا الأسبوع")) {
            val since = java.time.LocalDate.now().minusDays(7)
                .format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
            val logs = repo.moodLogsSince(since)
            if (logs.isEmpty()) return AssistantDesktopReply("لا توجد تسجيلات مزاج في آخر 7 أيام.")
            val avg = logs.map { it.mood }.average()
            return AssistantDesktopReply("متوسط مزاجك آخر 7 أيام: ${"%.1f".format(avg)}/5 (${logs.size} تسجيلات).")
        }
        if (input.contains("وردي") || input.contains("تقدم الورد")) {
            val settings = repo.wirdSettings()
            val total = repo.wirdTotalPages()
            return AssistantDesktopReply("وردك: سورة ${settings.surah}، سجّلت $total صفحة حتى الآن، وصفحة اليوم ${settings.nextPage(total)} من 604.")
        }

        // فتح أقسام
        val openMap = mapOf(
            "القران" to Screen.Quran, "المصحف" to Screen.Quran,
            "الاذكار" to Screen.Adhkar, "الأذكار" to Screen.Adhkar,
            "المهام" to Screen.Tasks, "مهامي" to Screen.Tasks,
            "مواقيت الصلاه" to Screen.Prayer, "مواقيت الصلاة" to Screen.Prayer,
            "الاعدادات" to Screen.Settings, "الإعدادات" to Screen.Settings,
            "التسبيح" to Screen.Tasbeeh,
        )
        for ((key, screen) in openMap) {
            if (input.contains("افتح $key") || input == key) {
                return AssistantDesktopReply(
                    "فتحت قسم «${screen.label}».",
                    listOf(AssistantDesktopAction.OpenSection(screen)),
                )
            }
        }

        if (input.contains("السلام") || input == "مرحبا" || input == "اهلا" || input == "أهلا") {
            val name = ""
            return AssistantDesktopReply(
                "أهلًا بك$name! أنا منظم، أساعدك في مهامك ووردك وعاداتك. جرّب: «أضف مهمة مذاكرة 30 دقيقة» أو «ما هي مهامي اليوم؟».",
            )
        }

        val facts = store.facts()
        val hint = if (facts.isNotEmpty()) "\nأتذكر عنك: ${facts.take(3).joinToString("؛ ") { "${it.key}: ${it.value}" }}." else ""
        return AssistantDesktopReply(
            "لم أفهم الطلب تمامًا. أستطيع: إضافة مهمة، إكمال مهمة، حذف مهمة (بتأكيد)، تسجيل الورد والمزاج والعادة، بدء جلسة تركيز، أو عرض مهامك وعاداتك.$hint",
        )
    }
}
