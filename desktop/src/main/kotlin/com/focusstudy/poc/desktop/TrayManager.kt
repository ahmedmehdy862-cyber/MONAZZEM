package com.focusstudy.poc.desktop

import java.awt.Image
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage

/**
 * شريط المهام (System Tray) + إشعارات ويندوز — المرحلة 5 (v36).
 *
 * أيقونة Tray مع 9 إجراءات سريعة (حسب الخطة §9.C)، وإشعارات بالون
 * عبر `TrayIcon.displayMessage` (AWT). إشعارات WinRT Toast خارج النطاق
 * (لا WinRT في المكدس — قرار موثق في التقرير §2.2).
 *
 * حماية المنصة: كل شيء هنا محمي بـ `SystemTray.isSupported()` وفحص
 * headless — على Linux في CI لا يُلمس AWT إطلاقًا.
 */

/** الإجراءات التسعة في قائمة Tray — نفس ترتيب خطة المرحلة 5. */
enum class TrayQuickAction(val label: String) {
    SHOW_APP("إظهار التطبيق"),
    QUICK_ADD("إضافة مهمة سريعة"),
    OPEN_TASKS("مهامي"),
    OPEN_TASBEEH("التسبيح"),
    START_FOCUS("بدء جلسة تركيز"),
    OPEN_PRAYER("مواقيت الصلاة"),
    OPEN_DASHBOARD("تخصيص واجهتي"),
    SYNC_NOW("مزامنة الآن"),
    EXIT("إغلاق التطبيق"),
}

object TrayNotifier {
    private var icon: TrayIcon? = null

    internal fun attach(icon: TrayIcon?) {
        this.icon = icon
    }

    /** بالون إشعار ويندوز — لا شيء إن لم تكن الأيقونة مثبّتة. */
    fun show(title: String, text: String) {
        runCatching { icon?.displayMessage(title, text, TrayIcon.MessageType.INFO) }
    }

    fun isInstalled(): Boolean = icon != null
}

class TrayManager(
    private val onAction: (TrayQuickAction) -> Unit,
) {
    private var trayIcon: TrayIcon? = null

    fun isSupported(): Boolean = runCatching {
        !java.awt.GraphicsEnvironment.isHeadless() && SystemTray.isSupported()
    }.getOrDefault(false)

    /** يثبّت الأيقونة والقائمة؛ يعيد false إن لم يكن Tray مدعومًا. */
    fun install(): Boolean {
        if (!isSupported()) return false
        if (trayIcon != null) return true
        return runCatching {
            val tray = SystemTray.getSystemTray()
            val image = trayImage()
            val popup = PopupMenu()
            for (action in TrayQuickAction.entries) {
                val item = MenuItem(action.label)
                item.addActionListener { onAction(action) }
                popup.add(item)
            }
            val icon = TrayIcon(image, "مُنظِّم", popup)
            icon.isImageAutoSize = true
            icon.addActionListener { onAction(TrayQuickAction.SHOW_APP) }
            tray.add(icon)
            trayIcon = icon
            TrayNotifier.attach(icon)
            true
        }.getOrDefault(false)
    }

    fun uninstall() {
        runCatching {
            trayIcon?.let { SystemTray.getSystemTray().remove(it) }
            trayIcon = null
            TrayNotifier.attach(null)
        }
    }

    private fun trayImage(): Image {
        val size = 32
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = java.awt.Color(0x16, 0xB8, 0xA6)
        g.fillRoundRect(0, 0, size, size, 8, 8)
        g.color = java.awt.Color.WHITE
        g.font = java.awt.Font("SansSerif", java.awt.Font.BOLD, 20)
        val fm = g.fontMetrics
        val text = "م"
        val x = (size - fm.stringWidth(text)) / 2
        val y = (size - fm.height) / 2 + fm.ascent
        g.drawString(text, x, y)
        g.dispose()
        return img
    }
}
