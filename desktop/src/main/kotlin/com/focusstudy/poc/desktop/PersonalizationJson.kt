package com.focusstudy.poc.desktop

/**
 * Layout JSON — v36 Phase 2.
 *
 * The cross-platform exchange shape for a dashboard (registry-contract.md
 * §Layout JSON). Both platforms read and write exactly this shape, so a
 * layout exported on Android imports on Windows and vice versa. The local
 * store is the normalized SQLite tables (v19); this JSON is the export,
 * import, undo-snapshot and cross-platform format.
 *
 * Hand-rolled on purpose: the app has no JSON dependency in `:app`, and
 * `org.json` is part of the Android framework (unavailable to plain unit
 * tests). The codec is deliberately small — objects, arrays, strings,
 * numbers, booleans, null — and strict: malformed input decodes to null
 * instead of a half-broken layout.
 *
 * Shape (version 1):
 * {
 *   "version": 1,
 *   "dashboardId": "main",
 *   "name": "الرئيسية",
 *   "updatedAt": 1735689600000,
 *   "instances": [
 *     {"id": "inst-1", "widgetId": "today-tasks", "position": 0,
 *      "size": "medium", "visible": true,
 *      "settings": {"filter": "today", "maxItems": "5"}}
 *   ]
 * }
 */
object PersonalizationJson {

    const val CURRENT_VERSION = 1

    // ------------------------------------------------------------ encoding

    fun encodeLayout(layout: DashboardLayout): String {
        val instances = layout.orderedInstances.joinToString(",") { instance ->
            "{\"id\":${encodeString(instance.id)}," +
                "\"widgetId\":${encodeString(instance.widgetId)}," +
                "\"position\":${instance.position}," +
                "\"size\":${encodeString(instance.size.key)}," +
                "\"visible\":${instance.visible}," +
                "\"settings\":${encodeSettings(instance.settings)}}"
        }
        return "{\"version\":$CURRENT_VERSION," +
            "\"dashboardId\":${encodeString(layout.id)}," +
            "\"name\":${encodeString(layout.name)}," +
            "\"updatedAt\":${layout.updatedAt}," +
            "\"instances\":[$instances]}"
    }

    fun encodeSettings(settings: Map<String, String>): String {
        if (settings.isEmpty()) return "{}"
        return settings.entries.joinToString(",", "{", "}") { (key, value) ->
            "${encodeString(key)}:${encodeString(value)}"
        }
    }

    private fun encodeString(value: String): String {
        val out = StringBuilder("\"")
        for (ch in value) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch.code < 0x20) out.append("\\u%04x".format(ch.code)) else out.append(ch)
            }
        }
        return out.append("\"").toString()
    }

    // ------------------------------------------------------------ decoding

    /** Null when the JSON is malformed or the version is unsupported. */
    fun decodeLayout(json: String): DashboardLayout? {
        // Malformed input must decode to null, never throw: callers (import,
        // undo) treat null as "reject this layout".
        val parsed = runCatching { JsonParser(json).parseValue() }.getOrNull() as? Map<*, *>
            ?: return null
        val version = (parsed["version"] as? Number)?.toInt()
        if (version != null && version != CURRENT_VERSION) return null
        val id = parsed["dashboardId"] as? String ?: return null
        if (id.isBlank()) return null
        val name = parsed["name"] as? String ?: return null
        val updatedAt = (parsed["updatedAt"] as? Number)?.toLong() ?: 0L
        val rawInstances = parsed["instances"] as? List<*> ?: return null
        val instances = mutableListOf<WidgetInstance>()
        for (raw in rawInstances) {
            val obj = raw as? Map<*, *> ?: return null
            val widgetId = obj["widgetId"] as? String ?: return null
            // Unknown widget IDs are dropped, not fatal: a layout from a newer
            // version may reference widgets this build does not know yet.
            if (WidgetRegistry.byId(widgetId) == null) continue
            val instanceId = obj["id"] as? String ?: return null
            if (instanceId.isBlank()) return null
            val size = WidgetSize.from(obj["size"] as? String)
            val visible = obj["visible"] as? Boolean ?: true
            val settings = decodeSettingsMap(obj["settings"]) ?: return null
            instances.add(
                WidgetInstance(
                    id = instanceId, widgetId = widgetId,
                    position = instances.size, size = size,
                    visible = visible, settings = settings
                )
            )
        }
        return DashboardLayout(id = id, name = name, instances = instances, updatedAt = updatedAt)
    }

    /** Empty map when the JSON is malformed or missing (settings are optional). */
    fun decodeSettings(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        val parsed = runCatching { JsonParser(json).parseValue() }.getOrNull() as? Map<*, *> ?: return emptyMap()
        return decodeSettingsMap(parsed) ?: emptyMap()
    }

    private fun decodeSettingsMap(raw: Any?): Map<String, String>? {
        if (raw == null) return emptyMap()
        val map = raw as? Map<*, *> ?: return null
        val out = LinkedHashMap<String, String>()
        for ((key, value) in map) {
            val k = key as? String ?: return null
            val v = when (value) {
                is String -> value
                is Number -> value.toString()
                is Boolean -> value.toString()
                else -> return null
            }
            out[k] = v
        }
        return out
    }

    // ------------------------------------------------------- minimal parser

    private class JsonParser(private val text: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= text.length) throw IllegalArgumentException("unexpected end of JSON")
            return when (val ch = text[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val out = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return out
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                out[key] = parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return out
                    }
                    else -> throw IllegalArgumentException("expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val out = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return out
            }
            while (true) {
                out.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return out
                    }
                    else -> throw IllegalArgumentException("expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val out = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (pos >= text.length) throw IllegalArgumentException("dangling escape")
                        when (val esc = text[pos++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (pos + 4 > text.length) throw IllegalArgumentException("bad unicode escape")
                                val code = text.substring(pos, pos + 4).toIntOrNull(16)
                                    ?: throw IllegalArgumentException("bad unicode escape")
                                pos += 4
                                out.append(code.toChar())
                            }
                            else -> throw IllegalArgumentException("bad escape: $esc")
                        }
                    }
                    else -> out.append(ch)
                }
            }
            throw IllegalArgumentException("unterminated string")
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            if (!text.startsWith(literal, pos)) throw IllegalArgumentException("bad literal at $pos")
            pos += literal.length
            return value
        }

        private fun parseNumber(): Number {
            val start = pos
            while (pos < text.length && text[pos] in "-+0123456789.eE") pos++
            if (start == pos) throw IllegalArgumentException("bad value at $pos")
            val raw = text.substring(start, pos)
            return raw.toLongOrNull() ?: raw.toDoubleOrNull()
                ?: throw IllegalArgumentException("bad number: $raw")
        }

        private fun skipWhitespace() {
            while (pos < text.length && text[pos] in " \t\n\r") pos++
        }

        private fun peek(): Char {
            if (pos >= text.length) throw IllegalArgumentException("unexpected end of JSON")
            return text[pos]
        }

        private fun expect(ch: Char) {
            if (pos >= text.length || text[pos] != ch) throw IllegalArgumentException("expected '$ch' at $pos")
            pos++
        }
    }
}
