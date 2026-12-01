package com.focusstudy.poc

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Plays a short preview of a reminder tone. One player at a time; the real adhan preview in
 * [PrayerAdhanSounds] is stopped first so the two never overlap.
 */
internal object ReminderTonePreview {
    private var active: MediaPlayer? = null

    fun play(context: Context, uri: Uri) {
        stop()
        PrayerAdhanSounds.stopPreview()
        active = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context.applicationContext, uri)
                setOnCompletionListener { player ->
                    player.release()
                    if (active === player) active = null
                }
                setOnErrorListener { player, _, _ ->
                    player.release()
                    if (active === player) active = null
                    true
                }
                prepare()
                start()
            }
        }.getOrNull()
    }

    fun stop() {
        active?.runCatching {
            setOnCompletionListener(null)
            setOnErrorListener(null)
            stop()
            release()
        }
        active = null
    }
}

/**
 * One tone choice per alert type. The default is the longer bundled tone; the person can switch to
 * the short chime, any system ringtone, or silence. A change re-creates the channel because Android
 * fixes a channel's sound when it is created. None of this touches the adhan voice.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotificationToneCard() {
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    var pendingChannel by remember { mutableStateOf<AlertChannel?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val channel = pendingChannel
        pendingChannel = null
        if (channel != null && result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val picked: Uri? = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            if (picked != null) {
                NotificationSounds.setLocalChoice(context, channel.id, NotificationSounds.CUSTOM, picked.toString())
                AppNotifications.recreateChannel(context, channel)
                revision++
            }
        }
    }

    val rows = listOf(
        "المهام" to AppNotifications.TASK,
        "الامتحانات" to AppNotifications.EXAM,
        "الأذكار" to AppNotifications.DHIKR,
        "التنبيه قبل الصلاة" to AppNotifications.PRAYER_BEFORE
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                "نغمة التنبيهات",
                style = MaterialTheme.typography.titleSmall,
                color = FocusColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "نغمة طويلة (حوالي ١٢ ثانية) هي الافتراضية للتذكيرات، وهي منفصلة عن صوت الأذان. اختر لكل نوع ما يناسبك.",
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
            rows.forEach { (label, channel) ->
                val choice = remember(revision) {
                    NotificationSounds.localChoice(context, channel.id) ?: NotificationSounds.DEFAULT
                }
                Spacer(Modifier.height(10.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = FocusColors.TextSecondary)
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val options = listOf(
                        NotificationSounds.DEFAULT to "الطويلة",
                        NotificationSounds.CHIME to "القصيرة",
                        NotificationSounds.SILENT to "صامت"
                    )
                    options.forEach { (value, text) ->
                        FilterChip(
                            selected = choice == value,
                            onClick = {
                                NotificationSounds.setLocalChoice(context, channel.id, value)
                                AppNotifications.recreateChannel(context, channel)
                                revision++
                            },
                            label = { Text(text, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    FilterChip(
                        selected = choice == NotificationSounds.CUSTOM,
                        onClick = {
                            pendingChannel = channel
                            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION or RingtoneManager.TYPE_ALARM)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            }
                            runCatching { picker.launch(intent) }
                        },
                        label = { Text("نغمة من الهاتف", style = MaterialTheme.typography.labelSmall) }
                    )
                    TextButton(onClick = {
                        val uri = when (choice) {
                            NotificationSounds.CHIME -> AppNotifications.soundUri(context, R.raw.notification_chime)
                            NotificationSounds.CUSTOM -> NotificationSounds.localCustomUri(context, channel.id)
                                ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                            NotificationSounds.SILENT -> null
                            else -> AppNotifications.soundUri(context, R.raw.reminder_long)
                        }
                        if (uri != null) ReminderTonePreview.play(context, uri)
                    }) { Text("استمع", style = MaterialTheme.typography.labelSmall) }
                }
            }
            Spacer(Modifier.height(10.dp))
            var volumeStop by remember { mutableStateOf(AdhanVolumeStop.isEnabled(context)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("إيقاف الأذان بزر الصوت", style = MaterialTheme.typography.labelMedium, color = FocusColors.TextPrimary)
                    Text(
                        "اضغط رفع أو خفض الصوت لإسكات الأذان. تعمل فورًا والشاشة ظاهرة، وقد تتفاوت في الخلفية حسب الهاتف.",
                        style = MaterialTheme.typography.bodySmall,
                        color = FocusColors.TextSecondary
                    )
                }
                Switch(checked = volumeStop, onCheckedChange = {
                    volumeStop = it
                    AdhanVolumeStop.setEnabled(context, it)
                })
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "ملاحظة: لو أوقفت قناة من إعدادات النظام فلن تتغير حتى تفعّلها.",
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextMuted
            )
        }
    }
}
