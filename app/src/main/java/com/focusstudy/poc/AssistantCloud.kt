package com.focusstudy.poc

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/**
 * مساعد سحابي اختياري (BYOK): المستخدم يضيف مفتاحه المجاني بنفسه (Gemini أو
 * أي خدمة متوافقة مع OpenAI). الوضع الافتراضي والأساسي يبقى المحرك المحلي
 * بلا إنترنت. لا يُرسل شيء إلا بعد موافقة صريحة، ولا تُرسل الملاحظات.
 */
internal data class CloudConfig(
    val provider: String = PROVIDER_GEMINI,
    val apiKey: String = "",
    val model: String = DEFAULT_GEMINI_MODEL,
    val baseUrl: String = "",
    val enabled: Boolean = false,
    val consent: Boolean = false
) {
    val ready: Boolean get() = enabled && consent && apiKey.isNotBlank() && model.isNotBlank()

    companion object {
        const val PROVIDER_GEMINI = "gemini"
        const val PROVIDER_OPENAI = "openai"
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
    }
}

internal object AssistantCloudStore {
    private const val FILE = "assistant_cloud"

    fun load(context: Context): CloudConfig {
        val p = SecurePrefs.prefs(context, FILE)
        return CloudConfig(
            provider = p.getString("provider", CloudConfig.PROVIDER_GEMINI) ?: CloudConfig.PROVIDER_GEMINI,
            apiKey = p.getString("key", "") ?: "",
            model = p.getString("model", CloudConfig.DEFAULT_GEMINI_MODEL) ?: CloudConfig.DEFAULT_GEMINI_MODEL,
            baseUrl = p.getString("base_url", "") ?: "",
            enabled = p.getBoolean("enabled", false),
            consent = p.getBoolean("consent", false)
        )
    }

    fun save(context: Context, c: CloudConfig) {
        SecurePrefs.prefs(context, FILE).edit()
            .putString("provider", c.provider)
            .putString("key", c.apiKey.trim())
            .putString("model", c.model.trim())
            .putString("base_url", c.baseUrl.trim())
            .putBoolean("enabled", c.enabled)
            .putBoolean("consent", c.consent)
            .apply()
    }
}

/** نتيجة السحابة: نص للمستخدم + أفعال جاهزة للتنفيذ + أزرار تأكيد. */
internal data class CloudResult(
    val text: String,
    val actions: List<AssistantAction> = emptyList(),
    val chips: List<String> = emptyList()
)

/** تحويل أمر الأداة القادم من النموذج إلى فعل داخل التطبيق (دالة نقية قابلة للاختبار). */
internal object CloudToolMapper {
    const val MAX_ACTIONS = 4

    private fun str(a: Map<String, Any?>, k: String) = (a[k] as? String)?.trim().orEmpty()
    private fun num(a: Map<String, Any?>, k: String): Double? = when (val v = a[k]) {
        is Number -> v.toDouble()
        is String -> v.trim().toDoubleOrNull()
        else -> null
    }

    /** يرجع فعلًا أو null؛ المسح لا يرجع فعلًا أبدًا بل زر تأكيد (انظر [deleteChip]). */
    fun map(name: String, args: Map<String, Any?>, snapshot: AssistantSnapshot): AssistantAction? = when (name) {
        "add_task" -> str(args, "title").takeIf { it.isNotEmpty() }?.let {
            // الإضافة بموعد تمر عبر المحلل المحلي؛ هنا عنوان فقط.
            AssistantAction.AddTask(title = it, dueAt = null, priorityLevel = null, recurrence = Recurrence.NONE)
        }
        "complete_task" -> findTask(args, snapshot)?.let { AssistantAction.CompleteTask(it.id, it.title) }
        "rename_task" -> findTask(args, snapshot)?.let { t ->
            str(args, "new_title").takeIf { it.isNotEmpty() }?.let { AssistantAction.RenameTask(t.id, t.title, it) }
        }
        "log_habit" -> {
            val want = norm(str(args, "name"))
            snapshot.context.habitNames.entries.firstOrNull { norm(it.value) == want }
                ?.let { AssistantAction.LogHabit(it.key, it.value) }
        }
        "add_habit" -> str(args, "name").takeIf { it.isNotEmpty() }?.let { AssistantAction.AddHabit(it) }
        "log_mood" -> num(args, "mood")?.toInt()?.takeIf { it in 1..5 }?.let { AssistantAction.LogMood(it) }
        "add_money" -> num(args, "amount")?.takeIf { it > 0 }?.let {
            AssistantAction.AddMoney(
                income = str(args, "kind").lowercase() == "income",
                amount = it,
                category = str(args, "category").ifEmpty { "أخرى" },
                note = str(args, "note")
            )
        }
        "add_calories" -> num(args, "calories")?.toInt()?.takeIf { it > 0 }?.let {
            AssistantAction.AddCalories(str(args, "name").ifEmpty { "وجبة" }, it)
        }
        "open_screen" -> str(args, "route").takeIf { it in ROUTES }?.let { AssistantAction.OpenScreen(it, it) }
        else -> null
    }

    /** زر تأكيد المسح بنفس صيغة المحلل المحلي (لا مسح بلا ضغطة من المستخدم). */
    fun deleteChip(args: Map<String, Any?>, snapshot: AssistantSnapshot): String? =
        findTask(args, snapshot)?.let { "أكّد مسح ${it.title}" }

    private fun findTask(args: Map<String, Any?>, snapshot: AssistantSnapshot): AssistantTaskRef? {
        (num(args, "task_id")?.toLong())?.let { id -> snapshot.openTasks.firstOrNull { it.id == id }?.let { return it } }
        val want = norm(str(args, "title"))
        if (want.isEmpty()) return null
        return snapshot.openTasks.firstOrNull { norm(it.title) == want }
    }

    private fun norm(s: String) = AssistantEngine.normalizeArabic(s.trim().lowercase())

    val ROUTES = setOf(
        "tasks", "today", "quran", "adhkar", "calendar", "prayer_times", "updates",
        "settings", "life", "notifications", "skills", "goals", "assistant"
    )
}

internal object AssistantCloud {
    private val TOOLS: List<Triple<String, String, String>> = listOf(
        Triple("add_task", "أضف مهمة جديدة", """{"title":{"type":"string"}}"""),
        Triple("complete_task", "علّم مهمة مفتوحة كمنجزة", """{"task_id":{"type":"integer"},"title":{"type":"string"}}"""),
        Triple("rename_task", "غيّر اسم مهمة", """{"task_id":{"type":"integer"},"title":{"type":"string"},"new_title":{"type":"string"}}"""),
        Triple("delete_task", "اطلب مسح مهمة (يحتاج تأكيد المستخدم)", """{"task_id":{"type":"integer"},"title":{"type":"string"}}"""),
        Triple("log_habit", "سجّل عادة موجودة كمنجزة اليوم", """{"name":{"type":"string"}}"""),
        Triple("add_habit", "أضف عادة جديدة", """{"name":{"type":"string"}}"""),
        Triple("log_mood", "سجّل مزاج اليوم من 1 إلى 5", """{"mood":{"type":"integer"}}"""),
        Triple("add_money", "سجّل مصروفًا أو دخلًا (kind = expense أو income)", """{"kind":{"type":"string"},"amount":{"type":"number"},"category":{"type":"string"},"note":{"type":"string"}}"""),
        Triple("add_calories", "سجّل وجبة وسعراتها", """{"name":{"type":"string"},"calories":{"type":"integer"}}"""),
        Triple("open_screen", "افتح شاشة (route من القائمة)", """{"route":{"type":"string","enum":${CloudToolMapper.ROUTES.joinToString(",", "[", "]") { "\"$it\"" }}}}""")
    )

    /** سياق مضغوط بلا ملاحظات: أرقام وعناوين المهام وأسماء العادات فقط. */
    fun buildContext(s: AssistantSnapshot, assistantName: String): String = buildString {
        append("أنت $assistantName، مساعد داخل تطبيق منظم. ردّ بالعامية المصرية باختصار. ")
        append("استخدم الأدوات لتنفيذ طلبات المستخدم داخل التطبيق، ولا تخترع مهام أو عادات غير موجودة. ")
        append("للمسح استخدم delete_task فقط.\n")
        append("المستخدم: ").append(s.userName).append('\n')
        append("المهام المفتوحة: ")
        append(s.openTasks.take(25).joinToString("؛ ") { "#${it.id} ${it.title}" }.ifEmpty { "لا شيء" })
        append("\nالعادات: ")
        append(s.context.habitNames.values.take(20).joinToString("، ").ifEmpty { "لا شيء" })
    }

    private fun toolSchema(): JSONArray {
        val arr = JSONArray()
        TOOLS.forEach { (n, d, props) ->
            arr.put(JSONObject().put("name", n).put("description", d)
                .put("parameters", JSONObject().put("type", "object").put("properties", JSONObject(props))))
        }
        return arr
    }

    private fun argsMap(o: JSONObject?): Map<String, Any?> {
        if (o == null) return emptyMap()
        val m = HashMap<String, Any?>()
        o.keys().forEach { k -> m[k] = o.opt(k) }
        return m
    }

    private fun post(url: String, headers: Map<String, String>, body: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 10_000
            c.readTimeout = 25_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            return text
        } finally {
            c.disconnect()
        }
    }

    /** يرجع null عند أي فشل (لا مفتاح، لا إنترنت، حصة، رد غير مفهوم) فيبقى رد المحرك المحلي. */
    fun ask(cfg: CloudConfig, userText: String, snapshot: AssistantSnapshot, assistantName: String): CloudResult? =
        runCatching {
            val system = buildContext(snapshot, assistantName)
            val calls = ArrayList<Pair<String, Map<String, Any?>>>()
            var text = ""
            if (cfg.provider == CloudConfig.PROVIDER_OPENAI) {
                val base = cfg.baseUrl.trim().trimEnd('/').ifEmpty { "https://api.openai.com/v1" }
                val tools = JSONArray()
                for (i in 0 until toolSchema().length()) {
                    tools.put(JSONObject().put("type", "function").put("function", toolSchema().getJSONObject(i)))
                }
                val body = JSONObject().put("model", cfg.model)
                    .put("messages", JSONArray()
                        .put(JSONObject().put("role", "system").put("content", system))
                        .put(JSONObject().put("role", "user").put("content", userText)))
                    .put("tools", tools)
                val res = JSONObject(post("$base/chat/completions", mapOf("Authorization" to "Bearer ${cfg.apiKey}"), body.toString()))
                val msg = res.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                text = msg.optString("content", "")
                val tc = msg.optJSONArray("tool_calls")
                if (tc != null) for (i in 0 until tc.length()) {
                    val f = tc.getJSONObject(i).getJSONObject("function")
                    calls += f.getString("name") to argsMap(runCatching { JSONObject(f.optString("arguments", "{}")) }.getOrNull())
                }
            } else {
                val body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", userText)))))
                    .put("tools", JSONArray().put(JSONObject().put("functionDeclarations", toolSchema())))
                val url = "https://generativelanguage.googleapis.com/v1beta/models/${cfg.model}:generateContent"
                val res = JSONObject(post(url, mapOf("x-goog-api-key" to cfg.apiKey), body.toString()))
                val parts = res.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                for (i in 0 until parts.length()) {
                    val p = parts.getJSONObject(i)
                    if (p.has("text")) text += p.getString("text")
                    p.optJSONObject("functionCall")?.let { calls += it.getString("name") to argsMap(it.optJSONObject("args")) }
                }
            }
            val actions = ArrayList<AssistantAction>()
            val chips = ArrayList<String>()
            for ((name, args) in calls.take(CloudToolMapper.MAX_ACTIONS)) {
                if (name == "delete_task") CloudToolMapper.deleteChip(args, snapshot)?.let { chips += it }
                else CloudToolMapper.map(name, args, snapshot)?.let { actions += it }
            }
            val reply = text.trim().ifEmpty { if (actions.isEmpty() && chips.isEmpty()) return@runCatching null else "تمام." }
            CloudResult(reply, actions, chips)
        }.getOrNull()
}
