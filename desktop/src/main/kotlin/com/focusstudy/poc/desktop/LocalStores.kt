package com.focusstudy.poc.desktop

import java.io.File
import java.util.Properties

/**
 * مخزن إعدادات محلي صغير فوق ملف properties في مجلد بيانات التطبيق
 * (%APPDATA%\Monazzem). للقيم غير الحساسة فقط — لا كلمات مرور ولا
 * أسرار أبدًا (كلمة مرور المزامنة في Credential Manager حصرًا).
 *
 * كل ملف إعدادات له مثيله الخاص؛ القراءة متسامحة (ملف مفقود أو تالف
 * يعيد القيم الافتراضية)، والكتابة ذرّية قدر الإمكان (ملف مؤقت ثم
 * إعادة تسمية) حتى لا يتلف الملف إن أُغلق التطبيق أثناء الحفظ.
 */
class DesktopPropsStore(private val file: File) {
    private val lock = Any()

    fun get(key: String, default: String? = null): String? = synchronized(lock) {
        load()[key] ?: default
    }

    fun getBoolean(key: String, default: Boolean): Boolean =
        get(key)?.toBooleanStrictOrNull() ?: default

    fun getInt(key: String, default: Int): Int =
        get(key)?.toIntOrNull() ?: default

    fun getDouble(key: String, default: Double): Double =
        get(key)?.toDoubleOrNull() ?: default

    fun put(key: String, value: String) = synchronized(lock) {
        val props = load()
        props[key] = value
        save(props)
    }

    fun putAll(values: Map<String, String>) = synchronized(lock) {
        val props = load()
        props.putAll(values)
        save(props)
    }

    fun remove(key: String) = synchronized(lock) {
        val props = load()
        props.remove(key)
        save(props)
    }

    fun all(): Map<String, String> = synchronized(lock) { load().toMap() }

    private fun load(): MutableMap<String, String> {
        val result = mutableMapOf<String, String>()
        if (!file.isFile) return result
        runCatching {
            Properties().apply { file.inputStream().use { load(it) } }
                .forEach { k, v -> result[k.toString()] = v.toString() }
        }
        return result
    }

    private fun save(props: Map<String, String>) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            Properties().apply {
                props.forEach { (k, v) -> setProperty(k, v) }
                tmp.outputStream().use { store(it, "Monazzem desktop settings — no secrets") }
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }
}

/** إعدادات تطبيق ويندوز المحلية (سمة، درج، بدء تلقائي، ويدجت عائمة). */
class DesktopSettings(private val store: DesktopPropsStore) {
    /** dark / light / system — system تعني فاتحًا حتى يصل كشف نظام ويندوز. */
    var theme: String
        get() = store.get("theme", "system") ?: "system"
        set(value) = store.put("theme", value)
    var trayEnabled: Boolean
        get() = store.getBoolean("tray_enabled", true)
        set(value) = store.put("tray_enabled", value.toString())
    var autoStartEnabled: Boolean
        get() = store.getBoolean("auto_start", false)
        set(value) = store.put("auto_start", value.toString())
    var floatingWidgetsEnabled: Boolean
        get() = store.getBoolean("floating_widgets", true)
        set(value) = store.put("floating_widgets", value.toString())
    var notificationsEnabled: Boolean
        get() = store.getBoolean("notifications_enabled", true)
        set(value) = store.put("notifications_enabled", value.toString())
    /** اسم العرض المحلي فقط — لا يُرفع ولا يُزامَن أبدًا. */
    var displayName: String
        get() = store.get("display_name", "") ?: ""
        set(value) = store.put("display_name", value)

    companion object {
        fun default(dataDir: File): DesktopSettings =
            DesktopSettings(DesktopPropsStore(File(dataDir, "settings.properties")))
    }
}

/**
 * سجل إشعارات محلي — إدخالات نصية قصيرة تُعرض في مركز الإشعارات.
 * يُحفظ في ملف إعدادات منفصل (بحد أقصى 50 إدخالًا، الأحدث أولًا).
 * لا يحتوي أي بيانات حساسة ولا كلمات مرور.
 */
class NotificationLog(private val store: DesktopPropsStore) {
    data class Entry(val at: Long, val kind: String, val text: String)

    fun add(kind: String, text: String) {
        val entries = list().take(49)
        val encoded = entries.joinToString("\n") { "${it.at}\t${it.kind}\t${it.text.replace("\n", " ")}" }
        val line = "${System.currentTimeMillis()}\t$kind\t${text.replace("\n", " ")}"
        store.put("entries", if (encoded.isEmpty()) line else "$line\n$encoded")
    }

    fun list(): List<Entry> {
        val raw = store.get("entries", "") ?: return emptyList()
        return raw.lines().mapNotNull { line ->
            val parts = line.split("\t", limit = 3)
            if (parts.size < 3) null
            else Entry(parts[0].toLongOrNull() ?: return@mapNotNull null, parts[1], parts[2])
        }
    }

    fun clear() = store.put("entries", "")

    companion object {
        fun default(dataDir: File): NotificationLog =
            NotificationLog(DesktopPropsStore(File(dataDir, "notifications.properties")))
    }
}

/** نية اليوم — نص قصير محلي ليوم واحد (D-3: محلي فقط، لا يُزامَن). */
class DailyIntentionStore(private val store: DesktopPropsStore) {
    fun get(today: String): String = store.get("intention_$today", "") ?: ""
    fun set(today: String, text: String) = store.put("intention_$today", text)

    companion object {
        fun default(dataDir: File): DailyIntentionStore =
            DailyIntentionStore(DesktopPropsStore(File(dataDir, "intention.properties")))
    }
}
