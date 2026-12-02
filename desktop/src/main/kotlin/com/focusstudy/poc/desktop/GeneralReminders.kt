package com.focusstudy.poc.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * تذكير عام على ويندوز — نفس منطق أندرويد حرفيًا: نص حر + وقت (+ تكرار يومي أو أسبوعي)،
 * يُحفظ على الجهاز فقط، ويظهر كإشعار من الصينية عند استحقاقه.
 */
internal data class GeneralReminder(val id: Long, val text: String, val at: Long, val repeat: String = REPEAT_NONE) {
    companion object {
        const val REPEAT_NONE = "none"
        const val REPEAT_DAILY = "daily"
        const val REPEAT_WEEKLY = "weekly"
    }
}

/** نفس المنطق الخالص في أندرويد، حتى يتطابق السلوك على الجهازين. */
internal object GeneralReminderLogic {
    fun due(items: List<GeneralReminder>, now: Long): List<GeneralReminder> = items.filter { it.at <= now }

    /** الوقوع التالي بعد الإطلاق: null للتذكير لمرة واحدة. */
    fun advance(item: GeneralReminder, now: Long, zone: ZoneId): GeneralReminder? {
        val step = when (item.repeat) {
            GeneralReminder.REPEAT_DAILY -> 1L
            GeneralReminder.REPEAT_WEEKLY -> 7L
            else -> return null
        }
        var next = LocalDateTime.ofInstant(Instant.ofEpochMilli(item.at), zone)
        var guard = 0
        while (next.atZone(zone).toInstant().toEpochMilli() <= now && guard++ < 4000) next = next.plusDays(step)
        return item.copy(at = next.atZone(zone).toInstant().toEpochMilli())
    }
}

internal object GeneralReminderStore {
    private const val KEY = "general_reminders"
    private const val MAX_ITEMS = 100

    fun load(store: MetaStore): List<GeneralReminder> {
        val raw = store.get(KEY) ?: return emptyList()
        return runCatching {
            (Json.parseToJsonElement(raw) as? JsonArray)?.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                GeneralReminder(
                    o["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null,
                    o["text"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                    o["at"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null,
                    o["repeat"]?.jsonPrimitive?.contentOrNull ?: GeneralReminder.REPEAT_NONE,
                )
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun save(store: MetaStore, items: List<GeneralReminder>) {
        val array = buildJsonArray {
            items.sortedBy { it.at }.take(MAX_ITEMS).forEach {
                add(
                    buildJsonObject {
                        put("id", it.id)
                        put("text", it.text)
                        put("at", it.at)
                        put("repeat", it.repeat)
                    }
                )
            }
        }
        store.put(KEY, array.toString())
    }

    fun add(store: MetaStore, text: String, at: Long, repeat: String): GeneralReminder? {
        val clean = text.trim().take(200)
        if (clean.isEmpty()) return null
        val item = GeneralReminder(System.currentTimeMillis(), clean, at, repeat)
        save(store, load(store) + item)
        return item
    }

    fun remove(store: MetaStore, id: Long) = save(store, load(store).filterNot { it.id == id })
}

internal object GeneralReminderRunner {
    /** يُطلق كل تذكير مستحق ويقدّم المكرر منه — ينادى من حلقة Main كل نصف دقيقة. */
    fun tick(
        store: MetaStore,
        send: (title: String, body: String) -> Unit,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ) {
        val items = GeneralReminderStore.load(store)
        val due = GeneralReminderLogic.due(items, nowMillis)
        if (due.isEmpty()) return
        val dueIds = due.map { it.id }.toSet()
        due.forEach { send("تذكير", it.text) }
        val remaining = items.filterNot { it.id in dueIds } +
            due.mapNotNull { GeneralReminderLogic.advance(it, nowMillis, zone) }
        GeneralReminderStore.save(store, remaining)
    }
}
