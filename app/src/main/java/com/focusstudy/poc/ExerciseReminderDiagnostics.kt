package com.focusstudy.poc

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant

/** Plain-Arabic reason for a log code written by the exercise reminder path. */
internal fun exerciseResultText(action: String): String = when {
    action == "alarm_received" -> "وصل المنبّه وبدأ فحص الإرسال"
    action == "skipped_logged" -> "تخطّيناه لأنك سجّلت تمرين اليوم"
    action == "skipped_week_complete" -> "تخطّيناه لأنك أنهيت تمارين الأسبوع"
    action.startsWith("deferred:") -> "تأجّل بسبب: " + deferLabel(action.removePrefix("deferred:"))
    action.startsWith("dropped:") -> "لم يُرسل بسبب: " + dropLabel(action.removePrefix("dropped:"))
    action == "" -> "أُرسل الإشعار"
    else -> "حالة: $action"
}

private fun deferLabel(key: String): String =
    DeferReason.entries.firstOrNull { it.key() == key }?.label ?: key

private fun dropLabel(key: String): String =
    DropReason.entries.firstOrNull { it.key() == key }?.label ?: key

private val DAY_ORDER = listOf(
    DayOfWeek.SATURDAY, DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY
)

private fun dayName(day: DayOfWeek): String = when (day) {
    DayOfWeek.SATURDAY -> "السبت"
    DayOfWeek.SUNDAY -> "الأحد"
    DayOfWeek.MONDAY -> "الاثنين"
    DayOfWeek.TUESDAY -> "الثلاثاء"
    DayOfWeek.WEDNESDAY -> "الأربعاء"
    DayOfWeek.THURSDAY -> "الخميس"
    DayOfWeek.FRIDAY -> "الجمعة"
}

/** Day chips (user-chosen workout days), status lines, alarm test and the battery guide. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExerciseReminderDiagnosticsCard(context: Context, onChanged: () -> Unit) {
    var revision by remember { mutableStateOf(0) }
    var guide by remember { mutableStateOf(false) }
    var testAt by remember { mutableStateOf<Long?>(null) }
    @Suppress("UNUSED_EXPRESSION") revision
    val settings = ExerciseReminderPrefs.load(context)
    val exact = NotificationMaintenance.canScheduleExact(context)
    val canPost = AppNotifications.canPost(context)
    val batteryFree = runCatching {
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true
    }.getOrDefault(false)
    val channelOn = runCatching {
        AppNotifications.manager(context).getNotificationChannel(AppNotifications.DAILY.id)
            ?.importance != android.app.NotificationManager.IMPORTANCE_NONE
    }.getOrDefault(true)
    val next = if (settings.enabled) {
        ExerciseReminderScheduler.nextPlanOccurrence(
            settings.hour, settings.minute, System.currentTimeMillis(), AppTimeZone.zone(context), settings.days
        )
    } else null
    val last = ExerciseReminderScheduler.lastResult(context)

    Column(Modifier.fillMaxWidth()) {
        Text("أيام التذكير", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DAY_ORDER.forEach { day ->
                FilterChip(
                    selected = day in settings.days,
                    onClick = {
                        val updated = if (day in settings.days) settings.days - day else settings.days + day
                        if (updated.isNotEmpty()) {
                            ExerciseReminderPrefs.save(context, settings.copy(days = updated))
                            ExerciseReminderScheduler.schedule(context)
                            revision++
                            onChanged()
                        }
                    },
                    label = { Text(dayName(day)) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("حالة التذكير على جهازك", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        StatusLine("الإشعارات", if (canPost) "مسموحة" else "محجوبة — فعّلها من إعدادات التطبيق", canPost)
        StatusLine("قناة التذكيرات اليومية", if (channelOn) "تعمل" else "موقوفة من إعدادات النظام", channelOn)
        StatusLine("المنبّه الدقيق", if (exact) "مسموح" else "غير مسموح — قد يتأخر التذكير", exact)
        StatusLine("توفير البطارية", if (batteryFree) "التطبيق مستثنى" else "قد يوقف النظام المنبّه", batteryFree)
        if (next != null) {
            val whenText = java.time.LocalDateTime.ofInstant(Instant.ofEpochMilli(next), AppTimeZone.zone(context))
            StatusLine(
                "الموعد القادم",
                "${dayName(whenText.dayOfWeek)} ${String.format(java.util.Locale.US, "%02d:%02d", whenText.hour, whenText.minute)}",
                true
            )
        }
        StatusLine("آخر نتيجة", last?.let { exerciseResultText(it.action) } ?: "لم يصل أي تذكير بعد", last != null)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!exact) {
                TextButton(onClick = { NotificationMaintenance.openExactAlarmSettings(context) }) { Text("السماح بالمنبّه الدقيق") }
            }
            TextButton(onClick = {
                testAt = ExerciseReminderScheduler.scheduleAlarmTest(context)
                revision++
            }) { Text("اختبر المنبّه الحقيقي بعد دقيقة") }
            TextButton(onClick = { guide = true }) { Text("دليل إعدادات البطارية") }
        }
        testAt?.let {
            Text(
                "جُدول اختبار بعد دقيقة. أغلق التطبيق وانتظر: إن لم يصلك إشعار «هكذا يظهر تذكير التمارين» فالنظام يمنع المنبّه.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (guide) {
        AlertDialog(
            onDismissRequest = { guide = false },
            title = { Text("حتى يصلك التذكير في موعده") },
            text = {
                Text(
                    "بعض الهواتف (شاومي وأوبو وفيفو وسامسونج وغيرها) توقف التطبيقات المغلقة وتمنع منبّهاتها.\n\n" +
                        "١. افتح إعدادات التطبيق وفعّل «التشغيل التلقائي» أو «Autostart».\n" +
                        "٢. في البطارية اختر «بلا قيود» أو «No restrictions» للتطبيق.\n" +
                        "٣. ثبّت التطبيق في قائمة التطبيقات الأخيرة إن وُجد هذا الخيار.\n" +
                        "٤. اسمح بالمنبّهات والتذكيرات الدقيقة.\n\n" +
                        "ثم اضغط «اختبر المنبّه الحقيقي بعد دقيقة» وأغلق التطبيق للتأكد."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    guide = false
                }) { Text("افتح إعدادات التطبيق") }
            },
            dismissButton = {
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    guide = false
                }) { Text("إعدادات البطارية") }
            }
        )
    }
}

@Composable
private fun StatusLine(label: String, value: String, ok: Boolean) {
    Text(
        text = (if (ok) "✓ " else "✗ ") + label + ": " + value,
        style = MaterialTheme.typography.bodySmall,
        color = if (ok) FocusColors.TextSecondary else FocusColors.Rose
    )
}
