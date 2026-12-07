package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/**
 * نقطة دخول نسخة ويندوز: نافذة سطح مكتب عربية RTL بعنوان «مُنظِّم».
 *
 * لا Android SDK ولا أي كود أندرويد هنا — JVM خالص (Compose Multiplatform).
 * قاعدة البيانات المحلية في %APPDATA%\Monazzem\monazzem.db.
 */
fun main() = application {
    remember { CrashLog.install() }
    remember { RemoteContent.applyCached() }
    val repository = remember { DesktopRepository(DesktopDatabase.open(SyncStore.dataDir())) }
    remember { TasbeehDesktop.init(repository) }
    val appState = remember { DesktopAppState(repository) }
    val trayNextPrayer = remember { androidx.compose.runtime.mutableStateOf("…") }
    val trayAdhkarProgress = remember { androidx.compose.runtime.mutableStateOf("…") }
    val trayWirdOpen = remember { androidx.compose.runtime.mutableStateOf(false) }
    val trayPending = remember { androidx.compose.runtime.mutableStateOf(emptyList<PrayerFollowUpDesktop.Pending>()) }
    val trayState = rememberTrayState()
    val trayIcon = remember {
        object : androidx.compose.ui.graphics.painter.Painter() {
            override val intrinsicSize = androidx.compose.ui.geometry.Size(32f, 32f)
            override fun androidx.compose.ui.graphics.drawscope.DrawScope.onDraw() {
                drawRect(androidx.compose.ui.graphics.Color(0xFF16B8A6))
            }
        }
    }
    Tray(
        state = trayState,
        icon = trayIcon,
        tooltip = "مُنظِّم",
        menu = {
            Item(trayNextPrayer.value, onClick = {})
            Item(trayAdhkarProgress.value, onClick = {})
            trayPending.value.forEach { pending ->
                PrayerStatus.entries.forEach { status ->
                    Item("سجّل ${pending.name}: ${status.label}", onClick = {
                        repository.setPrayerStatus(pending.day, PrayerFollowUpDesktop.slotOf(pending.index), status, false)
                        trayPending.value = trayPending.value.filterNot { it == pending }
                    })
                }
            }
            if (trayWirdOpen.value) {
                Item("تم ✅ سجّلت ورد اليوم", onClick = {
                    val base = repository.wirdSettings()
                    val s = WirdPlanDesktop.effective(repository, base, repository.wirdTotalPages())
                    repository.logWird(todayKey(), s.pagesPerDay, base.surah)
                    trayWirdOpen.value = false
                    appState.refresh()
                })
            }
            Item("تسبيح +1 — اليوم: ${TasbeehDesktop.todayCount}", onClick = { if (!TasbeehPause.paused) TasbeehDesktop.increment() })
            Item("إيقاف الأذان", onClick = { AdhanPlayer.stop() })
            Item("نافذة مصغرة", onClick = { appState.showDashboard = true })
            Item("خروج", onClick = ::exitApplication)
        },
    )
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { RemoteContent.refreshIfDue() } }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        var lastFired: String? = null
        while (true) {
            runCatching {
                if (repository.syncMeta("pref_adhan_enabled") != "0") {
                    val zone = java.time.ZoneId.systemDefault()
                    val now = System.currentTimeMillis()
                    val date = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                    val lat = repository.syncMeta("pref_prayer_lat")?.toDoubleOrNull() ?: 30.0444
                    val lon = repository.syncMeta("pref_prayer_lon")?.toDoubleOrNull() ?: 31.2357
                    val times = desktopPrayerTimes(
                        lat, lon, date,
                        repository.syncMeta("pref_prayer_method") ?: "EGYPTIAN",
                        repository.syncMeta("pref_prayer_hanafi") == "1"
                    )
                    dueAlert(date.toString(), times, now, lastFired)?.let { due ->
                        lastFired = due.key
                        trayState.sendNotification(Notification("حان وقت صلاة ${due.name}", "الله أكبر، الله أكبر"))
                        AdhanPlayer.play()
                    }
                }
            }
            kotlinx.coroutines.delay(10_000)
        }
    }
    // Widget surface for Windows: the tray carries what Android home-screen widgets
    // carry (next prayer, adhkar progress, tasbeeh +1), refreshed twice a minute.
    // The same loop fires the dhikr reminders (spoken + notification).
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val fmt = java.text.SimpleDateFormat("HH:mm")
        while (true) {
            runCatching {
                val zone = java.time.ZoneId.systemDefault()
                val now = System.currentTimeMillis()
                val date = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                val lat = repository.syncMeta("pref_prayer_lat")?.toDoubleOrNull() ?: 30.0444
                val lon = repository.syncMeta("pref_prayer_lon")?.toDoubleOrNull() ?: 31.2357
                val times = desktopPrayerTimes(
                    lat, lon, date,
                    repository.syncMeta("pref_prayer_method") ?: "EGYPTIAN",
                    repository.syncMeta("pref_prayer_hanafi") == "1"
                )
                val idx = times.indexOfFirst { it > now }
                trayNextPrayer.value = if (idx >= 0) {
                    "الصلاة القادمة: ${prayerLabel(idx, date)} ${fmt.format(java.util.Date(times[idx]))}"
                } else "الصلاة القادمة: الفجر غدًا"
                fun adhkarDone(period: String): String {
                    val saved = repository.syncMeta("pref_adhkar_${period}_$date") ?: return "0/24"
                    val left = saved.split(',').mapNotNull { it.toIntOrNull() }
                    return "${left.count { it <= 0 }}/${left.size}"
                }
                trayAdhkarProgress.value = "الأذكار — صباح: ${adhkarDone("m")} · مساء: ${adhkarDone("e")}"
                trayWirdOpen.value = !repository.wirdLogged(todayKey()) &&
                    !repository.wirdSettings().isCompleted(repository.wirdTotalPages())
                UnfinishedNudgeDesktop.tick(repository, { title, body -> trayState.sendNotification(Notification(title, body)) })
                DhikrRemindersDesktop.tick(repository) { title, body ->
                    trayState.sendNotification(Notification(title, body))
                }
            }
            kotlinx.coroutines.delay(30_000)
        }
    }
    // تذكير تسجيل الصلاة بعد ١٥ دقيقة (يُطفأ من الإعدادات). لا يُرسل إن سُجّلت الصلاة.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val notified = HashSet<String>()
        while (true) {
            runCatching {
                val zone = java.time.ZoneId.systemDefault()
                val now = System.currentTimeMillis()
                val date = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                val enabled = repository.syncMeta(PrayerFollowUpDesktop.ENABLED_KEY) != "0"
                val lat = repository.syncMeta("pref_prayer_lat")?.toDoubleOrNull() ?: 30.0444
                val lon = repository.syncMeta("pref_prayer_lon")?.toDoubleOrNull() ?: 31.2357
                val times = desktopPrayerTimes(
                    lat, lon, date,
                    repository.syncMeta("pref_prayer_method") ?: "EGYPTIAN",
                    repository.syncMeta("pref_prayer_hanafi") == "1"
                )
                val today = repository.prayerHistory(date, date)[date].orEmpty()
                if (enabled) {
                    PrayerFollowUpDesktop.due(date.toString(), times, now, notified).forEach { i ->
                        notified += "$date:$i"
                        if (PrayerFollowUpDesktop.slotOf(i) !in today) {
                            val name = prayerLabel(i, date)
                            trayState.sendNotification(Notification(PrayerFollowUpDesktop.title(name), PrayerFollowUpDesktop.body(name)))
                            trayPending.value = trayPending.value + PrayerFollowUpDesktop.Pending(date, i, name, now)
                        }
                    }
                }
                trayPending.value = trayPending.value.filter { p ->
                    val logged = repository.prayerHistory(p.day, p.day)[p.day]?.containsKey(PrayerFollowUpDesktop.slotOf(p.index)) == true
                    enabled && PrayerFollowUpDesktop.stillPending(p, now, logged)
                }
            }
            kotlinx.coroutines.delay(30_000)
        }
    }
    val smartStore = remember { RepoMetaStore(repository) }
    // Content flags (Quran kill switch): apply the last fetched set at once, then refresh
    // from the feed every 6 hours. Offline starts keep the persisted set.
    remember { UpdateCheck.applyCachedContentFlags(smartStore) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            runCatching { UpdateCheck.refreshContentFlags(smartStore) }
            kotlinx.coroutines.delay(6 * 60 * 60 * 1000L)
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(60_000)
        while (true) {
            runCatching {
                val v = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { UpdateCheck.versionToAnnounce(smartStore) }
                if (v != null) trayState.sendNotification(Notification(UpdateCheck.notificationTitle(), UpdateCheck.notificationBody(v)))
            }
            kotlinx.coroutines.delay(6 * 60 * 60 * 1000L)
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            runCatching {
                val notify: (String, String) -> Unit = { title, body ->
                    trayState.sendNotification(Notification(title, body))
                }
                SmartMessages.tick(smartStore, repository.tasks(), send = notify, courses = runCatching { repository.courses() }.getOrDefault(emptyList()))
                GeneralReminderRunner.tick(smartStore, notify)
            }
            kotlinx.coroutines.delay(30_000)
        }
    }
    if (appState.showDashboard) {
        Window(
            onCloseRequest = { appState.showDashboard = false },
            title = "مُنظِّم: نافذة مصغرة",
            alwaysOnTop = true,
            resizable = true,
            state = rememberWindowState(width = 340.dp, height = 620.dp),
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MonazzemDesktopTheme(dark = appState.dark, pack = appState.pack) {
                    DashboardContent(repository)
                }
            }
        }
    }
    Window(
        onCloseRequest = ::exitApplication,
        title = "مُنظِّم",
        state = rememberWindowState(width = 1100.dp, height = 760.dp),
    ) {
        // الواجهة كلها RTL حتى مع لغة نظام غير عربية.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            MonazzemDesktopTheme(dark = appState.dark, pack = appState.pack, glass = appState.sceneIntensity > 0.01f) {
                var consented by remember { androidx.compose.runtime.mutableStateOf(UserRegistryDesktop.consentAccepted(smartStore)) }
                androidx.compose.runtime.LaunchedEffect(consented) {
                    if (consented) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { UserRegistryDesktop.register(smartStore) }
                    }
                }
                if (!consented) {
                    PrivacyGate(
                        onAccept = { name -> UserRegistryDesktop.accept(smartStore, name); consented = true },
                        onExit = ::exitApplication,
                    )
                    return@MonazzemDesktopTheme
                }
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                    val activePhoto = appState.photoPackId
                    if (activePhoto != null && appState.sceneIntensity > 0.01f) {
                        PhotoLayer(activePhoto, appState.sceneIntensity, androidx.compose.material3.MaterialTheme.colorScheme.background, androidx.compose.ui.Modifier.fillMaxSize())
                    } else {
                        SceneLayer(appState.pack?.id, androidx.compose.material3.MaterialTheme.colorScheme.background, appState.sceneIntensity, androidx.compose.ui.Modifier.fillMaxSize())
                    }
                    App(appState)
                }
            }
        }
    }
}
