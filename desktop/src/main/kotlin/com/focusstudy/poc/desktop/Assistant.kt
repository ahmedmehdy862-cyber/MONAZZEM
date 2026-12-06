package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** أوامر المساعد المحلي في ويندوز: تعمل بلا إنترنت بالكامل. */
internal sealed class AssistantCommand {
    data class AddTask(val title: String, val minutes: Int) : AssistantCommand()
    data class AddNote(val text: String) : AssistantCommand()
    data class LogMood(val value: Int) : AssistantCommand()
    data class Spend(val amount: Double, val category: String) : AssistantCommand()
    data class AddHabit(val name: String) : AssistantCommand()
    data class LogLesson(val courseName: String?) : AssistantCommand()
    data object Summary : AssistantCommand()
    data object Unknown : AssistantCommand()
}

internal object AssistantParser {
    private val digits = mapOf(
        '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4',
        '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9',
    )

    fun normalize(text: String): String =
        text.map { digits[it] ?: it }.joinToString("").trim().replace(Regex("\\s+"), " ")

    private fun after(text: String, prefixes: List<String>): String? {
        for (p in prefixes) if (text.startsWith("$p ")) return text.removePrefix("$p ").trim()
        return null
    }

    fun parse(raw: String): AssistantCommand {
        val t = normalize(raw)
        if (t.isEmpty()) return AssistantCommand.Unknown
        if (t.startsWith("لخص") || t.startsWith("لخّص") || t.contains("ملخص يومي")) return AssistantCommand.Summary
        if ((t.contains("درس") || t.contains("حصة") || t.contains("حصه")) &&
            listOf("خلصت", "سجلت", "سجل", "ذاكرت", "خلص").any { t.contains(it) }) {
            val name = after(t, listOf("خلصت درس", "سجلت درس", "سجل درس", "ذاكرت درس", "خلصت من", "خلص درس"))
                ?.takeIf { it.isNotBlank() && it !in listOf("في كورس", "كورس") }
            return AssistantCommand.LogLesson(name)
        }
        after(t, listOf("ضيف مهمة", "أضف مهمة", "اضف مهمة", "مهمة جديدة"))?.let { body ->
            val m = Regex("^(.*?)\\s+(\\d{1,3})\\s*دقيقة?$").find(body)
            val title = m?.groupValues?.get(1) ?: body
            val minutes = m?.groupValues?.get(2)?.toIntOrNull()?.coerceIn(1, 720) ?: 30
            return if (title.isBlank()) AssistantCommand.Unknown else AssistantCommand.AddTask(title.trim(), minutes)
        }
        after(t, listOf("ملاحظة", "سجل ملاحظة", "سجّل ملاحظة"))?.let { return AssistantCommand.AddNote(it) }
        after(t, listOf("ضيف عادة", "أضف عادة", "اضف عادة"))?.let { return AssistantCommand.AddHabit(it) }
        Regex("^(?:مزاجي|المزاج)\\s+([1-5])$").find(t)?.let { return AssistantCommand.LogMood(it.groupValues[1].toInt()) }
        Regex("^(?:صرفت|دفعت)\\s+(\\d+(?:\\.\\d+)?)(?:\\s*(?:جنيه|ج))?(?:\\s+(?:على|في)\\s+(.+))?$").find(t)?.let {
            val amount = it.groupValues[1].toDoubleOrNull() ?: return AssistantCommand.Unknown
            val cat = it.groupValues[2].ifBlank { "أخرى" }
            return AssistantCommand.Spend(amount, cat)
        }
        return AssistantCommand.Unknown
    }
}

internal fun runAssistantCommand(state: DesktopAppState, cmd: AssistantCommand): String {
    val repo = state.repo
    return when (cmd) {
        is AssistantCommand.AddTask -> {
            repo.addTask(cmd.title, cmd.minutes); state.refresh()
            "تمت إضافة المهمة «${cmd.title}» (${minuteCount(cmd.minutes)})."
        }
        is AssistantCommand.AddNote -> {
            repo.saveNote(null, cmd.text.take(40), cmd.text); state.refresh()
            "تم حفظ الملاحظة."
        }
        is AssistantCommand.AddHabit -> {
            repo.addHabit(cmd.name); state.refresh()
            "تمت إضافة العادة «${cmd.name}»."
        }
        is AssistantCommand.LogMood -> {
            repo.logMood(todayKey(), cmd.value); state.refresh()
            "تم تسجيل المزاج ${cmd.value}/5."
        }
        is AssistantCommand.Spend -> {
            repo.addTransaction("expense", cmd.amount, cmd.category, "", todayKey()); state.refresh()
            "تم تسجيل مصروف ${cmd.amount.toLong()} على ${cmd.category}."
        }
        is AssistantCommand.LogLesson -> {
            val active = repo.courses().filter { !it.isDone }
            if (active.isEmpty()) {
                "لسه ما عندكش كورسات. ضيف أول كورس من شاشة «كورساتي»."
            } else {
                val pick = cmd.courseName?.let { wanted ->
                    active.firstOrNull { c ->
                        c.title.contains(wanted, true) || wanted.contains(c.title, true) ||
                            c.title.split(" ").any { it.length > 2 && wanted.contains(it, true) }
                    }
                } ?: active.minByOrNull { it.dueAt ?: Long.MAX_VALUE }
                if (pick == null) {
                    "درس في أنهي كورس؟ قول «خلصت درس» واسم الكورس."
                } else {
                    repo.setCourseLessons(pick.id, (pick.lessonsDone + 1).coerceAtMost(pick.lessonsTotal))
                    state.refresh()
                    val left = (pick.lessonsTotal - pick.lessonsDone - 1).coerceAtLeast(0)
                    if (left == 0) "سجّلت آخر درس في «${pick.title}». الكورس خلص، مبروك!" else "سجّلت درس في «${pick.title}». فاضل $left دروس."
                }
            }
        }
        AssistantCommand.Summary -> {
            val open = repo.tasks().count { !it.isDone }
            val mood = repo.moodFor(todayKey())
            "عندك $open مهمة مفتوحة. " + if (mood != null) "مزاج اليوم $mood/5." else "لم تسجّل مزاج اليوم بعد."
        }
        AssistantCommand.Unknown ->
            "جرّب: «ضيف مهمة مذاكرة 45 دقيقة»، «ملاحظة …»، «مزاجي 4»، «صرفت 50 على أكل»، «خلصت درس»، «لخص يومي»."
    }
}

@Composable
fun AssistantSection(state: DesktopAppState) {
    var input by remember { mutableStateOf("") }
    val log = remember { mutableStateListOf<String>() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("المساعد", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("يعمل بالكامل على جهازك بلا إنترنت.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f), label = { Text("اكتب أمرك") })
            Button(onClick = {
                if (input.isNotBlank()) {
                    log.add(0, runAssistantCommand(state, AssistantParser.parse(input)))
                    input = ""
                }
            }) { Text("نفّذ") }
        }
        for (line in log) Card(Modifier.fillMaxWidth()) { Text(line, Modifier.padding(12.dp)) }
    }
}
