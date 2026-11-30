package com.focusstudy.poc.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/**
 * نقطة دخول نسخة ويندوز: نافذة سطح مكتب عربية RTL بعنوان «مُنظِّم».
 *
 * لا Android SDK ولا أي كود أندرويد هنا — JVM خالص (Compose Multiplatform).
 * قاعدة البيانات المحلية في %APPDATA%\Monazzem\monazzem.db.
 *
 * المرحلة 5: أيقونة شريط المهام (Tray) مع 9 إجراءات سريعة، والويدجتات
 * العائمة كنوافذ مستقلة خارج نافذة التطبيق، وبدء التشغيل التلقائي
 * (اختياري، من الإعدادات). إغلاق النافذة الرئيسية يخفيها في الـ Tray
 * إن كان مفعّلًا، وإلا يخرج من التطبيق.
 */
fun main() = application {
    val repository = remember { DesktopRepository(DesktopDatabase.open(SyncStore.dataDir())) }
    val appState = remember { DesktopAppState(repository) }
    var windowVisible by remember { mutableStateOf(true) }
    val trayManager = remember {
        TrayManager { action ->
            when (action) {
                TrayQuickAction.SHOW_APP -> windowVisible = true
                TrayQuickAction.QUICK_ADD -> {
                    windowVisible = true
                    appState.screen = Screen.Tasks
                }
                TrayQuickAction.OPEN_TASKS -> {
                    windowVisible = true
                    appState.screen = Screen.Tasks
                }
                TrayQuickAction.OPEN_TASBEEH -> {
                    windowVisible = true
                    appState.screen = Screen.Tasbeeh
                }
                TrayQuickAction.START_FOCUS -> {
                    windowVisible = true
                    appState.screen = Screen.Focus
                    appState.focusTimer.start()
                }
                TrayQuickAction.OPEN_PRAYER -> {
                    windowVisible = true
                    appState.screen = Screen.Prayer
                }
                TrayQuickAction.OPEN_DASHBOARD -> {
                    windowVisible = true
                    appState.screen = Screen.Dashboard
                }
                TrayQuickAction.SYNC_NOW -> appState.syncNow()
                TrayQuickAction.EXIT -> exitApplication()
            }
        }
    }
    remember {
        if (appState.settings.trayEnabled) trayManager.install()
        // تطبيق اختيار بدء التشغيل المحفوظ (لا شيء على غير ويندوز).
        if (appState.settings.autoStartEnabled) AutoStartManager.apply(true)
        true
    }
    Window(
        onCloseRequest = {
            if (appState.settings.trayEnabled && TrayNotifier.isInstalled()) {
                windowVisible = false
                TrayNotifier.show("مُنظِّم", "التطبيق يعمل في الخلفية — انقر الأيقونة لإظهاره.")
            } else {
                trayManager.uninstall()
                exitApplication()
            }
        },
        title = "مُنظِّم",
        state = rememberWindowState(width = 1100.dp, height = 760.dp),
        visible = windowVisible,
    ) {
        // الواجهة كلها RTL حتى مع لغة نظام غير عربية.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            MonazzemDesktopTheme(dark = appState.dark) {
                App(appState)
            }
        }
    }
    // الويدجتات العائمة: نوافذ مستقلة خارج نافذة التطبيق، مواضعها محفوظة.
    if (appState.settings.floatingWidgetsEnabled) {
        for (widgetId in appState.floatingManager.openIds) {
            FloatingWidgetWindow(appState, appState.floatingManager, widgetId)
        }
    }
}
