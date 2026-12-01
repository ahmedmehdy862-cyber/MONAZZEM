package com.focusstudy.poc

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * One place for every alert that is meant to reach the screen, not just the shade.
 *
 * Android will not raise a heads-up banner for a channel created at IMPORTANCE_DEFAULT, and the
 * importance of an existing channel cannot be lowered or raised later. That is why the alert
 * channels below have new ids: upgrading the app creates them correctly even on a device that
 * already has the old, quiet channels. The focus-session channel deliberately stays outside
 * this helper and remains silent (no sound or vibration), though it is now DEFAULT importance
 * so it shows on the lock screen. (The old `session_summary` channel was removed
 * in phase 4: it was created but nothing ever posted on it.)
 *
 * The channel *sound* can be changed after creation, unlike importance. `soundKey` is the id the
 * admin dashboard uses to choose a sound per notification type, stored privately on the server and
 * cached on the device by [NotificationSounds].
 */
internal data class AlertChannel(
    val id: String,
    val name: String,
    val description: String,
    val soundRes: Int,
    val soundKey: String,
    val highPriority: Boolean = true,
    val category: String = NotificationCompat.CATEGORY_REMINDER,
    val alarmSound: Boolean = false
)

internal object AppNotifications {

    private const val TAG = "AppNotifications"

    private const val MIGRATION_PREFS = "notification_channel_migrations"
    private const val TEAM_UPDATE_DEFAULTED = "team_update_default_v1"
    private const val LONG_TONE_DEFAULTED = "long_tone_default_v1"

    /**
     * Part 7 splits prayer alerts in two channels. Their volume/importance and visibility are
     * permanently high; only the sound can change, and the per-prayer adhan/tone choice is applied
     * per notification on top of the channel default. New ids avoid inheriting an old quiet channel.
     */
    val PRAYER_AT = AlertChannel(
        id = "prayer_at_v4",
        name = "الأذان عند وقت الصلاة",
        description = "ظهور عاجل وصوت أذان عند دخول وقت كل صلاة.",
        soundRes = R.raw.adhan_local,
        soundKey = NotificationSounds.PRAYER,
        category = NotificationCompat.CATEGORY_ALARM,
        alarmSound = true
    )
    val PRAYER_BEFORE = AlertChannel(
        id = "prayer_before_v4",
        name = "تنبيه قبل الصلاة",
        description = "تنبيه عاجل قبل كل صلاة بالمدة والصوت الذي تختاره.",
        soundRes = R.raw.reminder_long,
        soundKey = NotificationSounds.PRAYER,
        category = NotificationCompat.CATEGORY_ALARM,
        alarmSound = true
    )
    val TASK = AlertChannel(
        id = "task_alerts_v3",
        name = "تنبيهات المهام العاجلة",
        description = "ظهور فوري على الشاشة مع صوت مميز عند استحقاق مهمة أو تأخرها.",
        soundRes = R.raw.reminder_long,
        soundKey = NotificationSounds.TASK
    )
    val EXAM = AlertChannel(
        id = "exam_alerts_v3",
        name = "تنبيهات الامتحانات",
        description = "عدّ تنازلي واضح قبل الامتحانات بالصوت والظهور على الشاشة.",
        soundRes = R.raw.reminder_long,
        soundKey = NotificationSounds.EXAM
    )
    /**
     * Team and update messages are ordinary, not urgent: they arrive at DEFAULT importance (no
     * heads-up banner) since phase 4. Their ids stay unchanged — [downgradeTeamAndUpdateChannels]
     * deletes and recreates them once on existing devices, because re-creating a channel with
     * the same id otherwise keeps its old importance.
     */
    val TEAM = AlertChannel(
        id = "team_alerts_v3",
        name = "رسائل الفريق",
        description = "رسالة من الفريق عند وصول إعلان أو تحديث.",
        soundRes = R.raw.notification_chime,
        soundKey = NotificationSounds.TEAM,
        highPriority = false
    )
    val UPDATE = AlertChannel(
        id = "update_alerts_v3",
        name = "تحديثات مُنظِّم",
        description = "إشعار واضح عند توفر إصدار جديد.",
        soundRes = R.raw.notification_chime,
        soundKey = NotificationSounds.UPDATE,
        highPriority = false
    )
    val DAILY = AlertChannel(
        id = "daily_encouragement_v3",
        name = "رسائل التشجيع",
        description = "رسائل صباحية ومسائية اختيارية بالصوت نفسه دون إزعاج الشاشة.",
        soundRes = R.raw.notification_chime,
        soundKey = NotificationSounds.DAILY,
        highPriority = false,
        category = NotificationCompat.CATEGORY_MESSAGE
    )
    val DHIKR = AlertChannel(
        id = "dhikr_reminders_v3",
        name = "تذكيرات الأذكار",
        description = "أذكار الصباح والمساء وبعد الظهر وقبل النوم في أوقاتها المناسبة.",
        soundRes = R.raw.reminder_long,
        soundKey = NotificationSounds.DHIKR,
        highPriority = false
    )
    /**
     * Silent, ongoing channel for the adhan playback service — never chooses an audible sound.
     * v2 (was v1 at IMPORTANCE_LOW): Android ignores an importance change on an existing
     * channel, so a new id is what makes DEFAULT importance (and lock-screen visibility)
     * apply on devices that already have the quiet v1 channel. It stays silent and ongoing.
     */
    val ADHAN_PLAYBACK = AlertChannel(
        id = "adhan_playback_v2",
        name = "تشغيل الأذان",
        description = "إشعار هادئ يبقي صوت الأذان يعمل حتى لو أُغلقت شاشة التنبيه.",
        soundRes = R.raw.notification_chime,
        soundKey = "",
        highPriority = false
    )

    /**
     * All channels whose sound the dashboard may change. The old `prayer_adhan_v3` channel is
     * gone from this list since phase 4: nothing ever posted on it (the v4 channels carry the
     * adhan), so it is no longer created. It may still appear in system settings on devices
     * that had it, idle, until Android removes it.
     */
    val ALL: List<AlertChannel> = listOf(PRAYER_AT, PRAYER_BEFORE, TASK, EXAM, TEAM, UPDATE, DAILY, DHIKR)

    /**
     * One-time downgrade of the team and update channels from HIGH to DEFAULT (phase 4).
     *
     * Android cannot change an existing channel's importance in place: creating a channel with
     * an id that already exists silently keeps the old importance. Each channel is therefore
     * deleted and created again with the same id, so the person keeps one channel per kind and
     * the new importance applies. A channel the person blocked in system settings
     * (IMPORTANCE_NONE) is left untouched — deleting and recreating it would silently unblock
     * messages they asked not to receive. A one-time flag keeps this from running on every
     * reschedule; deleting also drops any per-channel customisation (sound, vibration) on those
     * two channels only, which the in-app sound choices re-apply through [ensure].
     */
    fun downgradeTeamAndUpdateChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val prefs = context.getSharedPreferences(MIGRATION_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(TEAM_UPDATE_DEFAULTED, false)) return
        val manager = manager(context)
        // م4: لا يُثبَّت علم الترحيل إلا بعد نجاح الحذف وإعادة الإنشاء فعلًا لكل
        // قناة. قناة محظورة تُتخطى دون تثبيت العلم حتى يعمل الترحيل لاحقًا إن
        // ألغى المستخدم حظرها؛ وفشل الحذف يُسجَّل وتُعاد المحاولة في المرة القادمة.
        var allDone = true
        listOf(TEAM, UPDATE).forEach { channel ->
            val existing = runCatching { manager.getNotificationChannel(channel.id) }.getOrNull()
            when {
                existing == null -> ensure(context, channel)
                existing.importance == NotificationManager.IMPORTANCE_NONE -> {
                    Log.i(TAG, "channel ${channel.id} is blocked; skipping importance downgrade")
                    allDone = false
                }
                else -> {
                    val deleted = runCatching { manager.deleteNotificationChannel(channel.id) }.isSuccess
                    if (!deleted) {
                        Log.w(TAG, "failed to delete channel ${channel.id} for importance downgrade")
                        allDone = false
                    } else {
                        ensure(context, channel)
                    }
                }
            }
        }
        if (allDone) prefs.edit().putBoolean(TEAM_UPDATE_DEFAULTED, true).apply()
    }
    /**
     * Channels that carry the new longer reminder tone by default (tasks, exams, adhkar and the
     * pre-prayer alert). The adhan channel keeps the adhan; the team, update and encouragement
     * channels keep the short chime.
     */
    val LONG_TONE_CHANNELS: List<AlertChannel> get() = listOf(TASK, EXAM, DHIKR, PRAYER_BEFORE)

    /**
     * Android fixes a channel's sound when it is created, so existing devices keep the short chime
     * until the channel is deleted and created again. This runs once, skips a channel the person
     * blocked in system settings (re-creating it would silently unblock it), and only marks itself
     * done when every channel was handled.
     */
    fun migrateToLongTone(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val prefs = context.getSharedPreferences(MIGRATION_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(LONG_TONE_DEFAULTED, false)) return
        var allDone = true
        LONG_TONE_CHANNELS.forEach { channel ->
            if (!recreateChannel(context, channel)) allDone = false
        }
        if (allDone) prefs.edit().putBoolean(LONG_TONE_DEFAULTED, true).apply()
    }

    /**
     * Deletes and re-creates one channel so a changed sound takes effect. Returns false when the
     * channel is blocked (left untouched) or could not be deleted.
     */
    fun recreateChannel(context: Context, channel: AlertChannel): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val manager = manager(context)
        val existing = runCatching { manager.getNotificationChannel(channel.id) }.getOrNull()
        return when {
            existing == null -> { ensure(context, channel); true }
            existing.importance == NotificationManager.IMPORTANCE_NONE -> {
                Log.i(TAG, "channel ${channel.id} is blocked; leaving it as is")
                false
            }
            else -> {
                val deleted = runCatching { manager.deleteNotificationChannel(channel.id) }.isSuccess
                if (deleted) ensure(context, channel) else Log.w(TAG, "failed to recreate ${channel.id}")
                deleted
            }
        }
    }

    /** Playback channel is created separately: it must stay silent whatever the dashboard selects. */
    fun ensurePlaybackChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        // DEFAULT لا LOW: قناة LOW لا تظهر إشعاراتها على شاشة القفل أصلًا.
        // تبقى صامتة (بلا صوت ولا اهتزاز) لأنها إشعار مستمر لا تنبيه.
        val channel = NotificationChannel(
            ADHAN_PLAYBACK.id,
            ADHAN_PLAYBACK.name,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = ADHAN_PLAYBACK.description
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }
        manager(context).createNotificationChannel(channel)
    }

    private val vibration = longArrayOf(0, 180, 120, 260)

    fun soundUri(context: Context, resId: Int): Uri =
        Uri.parse("android.resource://${context.packageName}/$resId")

    /** Android's own notification/alarm sound, chosen by the person in system settings. */
    private fun systemSoundUri(channel: AlertChannel): Uri =
        Uri.parse(if (channel.alarmSound) "content://settings/system/alarm_alert" else "content://settings/system/notification_sound")

    fun canPost(context: Context): Boolean {
        if (!manager(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
    }

    fun manager(context: Context): NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /**
     * حالة إشعارات شاشة القفل لبطاقة مركز الإشعارات: المفتاح العام للنظام
     * + أي قناة تنبيه محظورة. القيمة العامة تُقرأ من Settings.Secure
     * (lock_screen_show_notifications، والافتراضي ظاهر)؛ وإن لم تكن قابلة
     * للقراءة على جهاز ما فالبطاقة توجّه المستخدم إلى «الإعدادات ←
     * الإشعارات ← شاشة القفل» برسالة واضحة.
     */
    data class LockScreenState(val systemShowsOnLock: Boolean, val blockedChannels: List<String>)

    fun lockScreenState(context: Context): LockScreenState {
        val systemShows = runCatching {
            Settings.Secure.getInt(context.contentResolver, "lock_screen_show_notifications", 1) == 1
        }.getOrNull() ?: true
        val blocked = (ALL + ADHAN_PLAYBACK).mapNotNull { channel ->
            val importance = runCatching { manager(context).getNotificationChannel(channel.id)?.importance }.getOrNull()
            if (importance == NotificationManager.IMPORTANCE_NONE) channel.name else null
        }
        return LockScreenState(systemShows, blocked)
    }

    /** Re-applies cached admin choices to channel sounds after the public feed is fetched. */
    fun refreshChannels(context: Context) = ALL.forEach { ensure(context, it) }

    /** The two adhan channels follow the voice chosen on the device, even for the default choice. */
    private fun defaultSoundRes(context: Context, channel: AlertChannel): Int =
        if (channel.id == PRAYER_AT.id) {
            PrayerAdhanSounds.resource(PrayerAlertPrefs.load(context).voice)
        } else channel.soundRes

    /** The person's own tone for this channel (set in the notification centre) wins over the dashboard. */
    private fun localSound(context: Context, channel: AlertChannel): Uri? {
        return when (NotificationSounds.localChoice(context, channel.id)) {
            null, NotificationSounds.DEFAULT -> NOT_SET
            NotificationSounds.SILENT -> null
            NotificationSounds.LONG -> soundUri(context, R.raw.reminder_long)
            NotificationSounds.CHIME -> soundUri(context, R.raw.notification_chime)
            NotificationSounds.SYSTEM -> systemSoundUri(channel)
            NotificationSounds.CUSTOM -> NotificationSounds.localCustomUri(context, channel.id)
                ?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: NOT_SET
            else -> NOT_SET
        }
    }

    private val NOT_SET: Uri = Uri.parse("about:not-set")

    private fun resolvedSound(context: Context, channel: AlertChannel): Uri? {
        val local = localSound(context, channel)
        if (local !== NOT_SET && local != NOT_SET) return local
        return dashboardSound(context, channel)
    }

    private fun dashboardSound(context: Context, channel: AlertChannel): Uri? =
        when (NotificationSounds.choice(context, channel.soundKey)) {
            NotificationSounds.LONG -> soundUri(context, R.raw.reminder_long)
            NotificationSounds.SILENT -> null
            NotificationSounds.CHIME -> soundUri(context, R.raw.notification_chime)
            NotificationSounds.ADHAN -> soundUri(
                context,
                PrayerAdhanSounds.resource(PrayerAlertPrefs.load(context).voice)
            )
            NotificationSounds.SYSTEM -> systemSoundUri(channel)
            else -> soundUri(context, defaultSoundRes(context, channel))
        }

    private fun audioAttributes(context: Context, channel: AlertChannel): AudioAttributes {
        // A full adhan needs alarm usage to play at its intended volume; the rest stay notification sounds.
        val useAlarm = channel.alarmSound || NotificationSounds.choice(context, channel.soundKey) == NotificationSounds.ADHAN
        return AudioAttributes.Builder()
            .setUsage(if (useAlarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    fun ensure(context: Context, channel: AlertChannel) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val attributes = audioAttributes(context, channel)
        val nativeChannel = NotificationChannel(
            channel.id,
            channel.name,
            if (channel.highPriority) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = channel.description
            setSound(resolvedSound(context, channel), attributes)
            enableVibration(true)
            vibrationPattern = vibration
            // المحتوى غير حساس (عناوين المهام، تذكير الورد، مواقيت الصلاة)
            // فيظهر كاملًا على شاشة القفل لا «مخفيًا».
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            if (channel.highPriority) {
                enableLights(true)
                lightColor = 0x5FE0CE
            }
        }
        manager(context).createNotificationChannel(nativeChannel)
    }

    fun builder(
        context: Context,
        channel: AlertChannel,
        title: String,
        message: String,
        contentIntent: PendingIntent,
        fullScreenIntent: PendingIntent? = null,
        largeIcon: Bitmap? = null,
        bigPicture: Bitmap? = null,
        deleteIntent: PendingIntent? = null,
        soundRes: Int? = null,
        soundIsAlarm: Boolean = false,
        silent: Boolean = false
    ): NotificationCompat.Builder {
        // Reading the cached choice here as well as in ensure() means a receiver firing while the
        // app is closed still uses the latest sound the admin published before the device went offline.
        ensure(context, channel)
        val sound = resolvedSound(context, channel)
        val notification = NotificationCompat.Builder(context, channel.id)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(contentIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(channel.category)
            .setPriority(
                if (channel.highPriority) NotificationCompat.PRIORITY_HIGH
                else NotificationCompat.PRIORITY_DEFAULT
            )
            .setVibrate(vibration)
            .setAutoCancel(true)
            .setShowWhen(true)
        // AudioAttributes are applied on the channel in ensure(); the per-notification Uri only
        // selects which of those configured sounds this alert uses. A per-prayer override also
        // sets its own attributes so an adhan played on the short-tone channel still uses alarm
        // volume, and a short tone on the adhan channel stays gentle.
        if (silent) notification.setSound(null)
        else if (soundRes != null) {
            notification.setSound(
                soundUri(context, soundRes),
                if (soundIsAlarm) AudioManager.STREAM_ALARM else AudioManager.STREAM_NOTIFICATION
            )
        } else if (sound == null) notification.setSound(null)
        else notification.setSound(sound)
        return notification.apply {
            if (fullScreenIntent != null) setFullScreenIntent(fullScreenIntent, true)
            if (largeIcon != null) setLargeIcon(largeIcon)
            // Art that belongs to the notification itself: shown when the notification is expanded.
            if (bigPicture != null) {
                setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(bigPicture)
                        .setBigContentTitle(title)
                        .setSummaryText(message)
                )
            }
            // A swipe is the only real "ignored" signal. Without this, blank actions were mistaken
            // for ignores and the adaptive policy silenced non-critical reminders after three sends.
            if (deleteIntent != null) setDeleteIntent(deleteIntent)
        }
    }
}
